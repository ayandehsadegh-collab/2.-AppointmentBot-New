package com.appointmentbot.capmonster.data

import com.appointmentbot.capmonster.api.CapMonsterApi
import com.appointmentbot.capmonster.api.CreateTaskRequest
import com.appointmentbot.capmonster.api.GetBalanceRequest
import com.appointmentbot.capmonster.api.GetTaskResultRequest
import com.appointmentbot.capmonster.api.GetTaskResultResponse
import com.appointmentbot.capmonster.model.CapMonsterError
import com.appointmentbot.capmonster.model.CaptchaRequestRecord
import com.appointmentbot.capmonster.model.CaptchaTask
import com.appointmentbot.capmonster.model.ConnectionResult
import com.appointmentbot.capmonster.model.PollingConfig
import com.appointmentbot.capmonster.model.RequestContext
import com.appointmentbot.capmonster.model.RequestStatus
import com.appointmentbot.capmonster.model.SolveOutcome
import com.appointmentbot.capmonster.model.StatusChange
import com.appointmentbot.capmonster.model.normalizeHost
import com.appointmentbot.capmonster.security.ApiKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID

/**
 * Single entry point for everything CapMonster-related. Every solve is tied to a profile and an
 * appointment request, recorded in the report at each status change, and gated by:
 * enabled switch -> authorized host -> API key -> cooldown -> duplicate guard.
 */
class CapMonsterRepository(
    private val api: CapMonsterApi,
    private val keyStore: ApiKeyStore,
    private val settingsStore: CapMonsterSettingsStore,
    private val historyStore: RequestHistoryStore,
    private val polling: PollingConfig = PollingConfig(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    val settings: StateFlow<CapMonsterSettings> get() = settingsStore.settings
    val history: Flow<List<CaptchaRequestRecord>> get() = historyStore.records

    private val inFlight = HashSet<String>()
    @Volatile private var cooldownUntil = 0L

    // ---------- settings / key management ----------

    fun hasApiKey(): Boolean = keyStore.exists()

    /** Returns false when the key is blank/contains whitespace or secure storage failed. */
    fun saveApiKey(raw: String): Boolean {
        val key = raw.trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) return false
        return try {
            keyStore.save(key)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun deleteApiKey() {
        keyStore.delete()
        settingsStore.update { it.copy(enabled = false) }
    }

    fun setEnabled(enabled: Boolean) = settingsStore.update { it.copy(enabled = enabled) }

    /** Adds a site the user confirmed allows automated captcha solving. Returns false if invalid. */
    fun authorizeHost(raw: String): Boolean {
        val host = normalizeHost(raw) ?: return false
        settingsStore.update { it.copy(authorizedHosts = it.authorizedHosts + host) }
        return true
    }

    fun revokeHost(host: String) = settingsStore.update { it.copy(authorizedHosts = it.authorizedHosts - host) }

    suspend fun clearHistory() = historyStore.clear()

    // ---------- connection check (getBalance) ----------

    suspend fun checkConnection(): ConnectionResult {
        val key = keyStore.load() ?: return connFail(CapMonsterError.NO_API_KEY)
        if (clock() < cooldownUntil) return connFail(CapMonsterError.COOLDOWN)
        return when (val attempt = safeCall { api.getBalance(GetBalanceRequest(key)) }) {
            is Attempt.Err -> ConnectionResult.Failed(attempt.error, attempt.message)
            is Attempt.Ok -> {
                val r = attempt.value
                if (r.errorId != 0) {
                    val e = CapMonsterError.fromApiCode(r.errorCode)
                    applyCooldown(e)
                    connFail(e)
                } else {
                    r.balance?.let { ConnectionResult.Connected(it) } ?: connFail(CapMonsterError.MALFORMED_RESPONSE)
                }
            }
        }
    }

    private fun connFail(e: CapMonsterError) = ConnectionResult.Failed(e, e.message)

    // ---------- solving ----------

    suspend fun solve(
        context: RequestContext,
        task: CaptchaTask,
        timeoutMs: Long = task.recommendedTimeoutMs,
    ): SolveOutcome {
        if (context.profileId.isBlank() || context.appointmentRequestId.isBlank()) {
            return SolveOutcome.Failure(null, CapMonsterError.INVALID_PARAMS, "شناسهٔ پروفایل و درخواست الزامی است.")
        }
        val host = task.websiteHost.orEmpty()
        val start = clock()
        var record = CaptchaRequestRecord(
            id = newId(),
            profileId = context.profileId,
            appointmentRequestId = context.appointmentRequestId,
            taskType = task.typeName,
            websiteHost = host,
            status = RequestStatus.READY,
            createdAt = start,
            updatedAt = start,
            transitions = listOf(StatusChange(RequestStatus.READY, start)),
        )
        historyStore.save(record)

        suspend fun move(status: RequestStatus, taskId: Long? = record.taskId, cost: Double? = record.cost, error: CapMonsterError? = null) {
            val now = clock()
            record = record.copy(
                status = status,
                taskId = taskId,
                cost = cost,
                updatedAt = now,
                errorCode = error?.let { it.apiCodes.firstOrNull() ?: it.name },
                errorMessage = error?.message,
                transitions = record.transitions + StatusChange(status, now),
            )
            historyStore.save(record)
        }

        suspend fun fail(
            error: CapMonsterError,
            message: String = error.message,
            status: RequestStatus = RequestStatus.FAILED,
        ): SolveOutcome.Failure {
            move(status, error = error)
            return SolveOutcome.Failure(record.id, error, message)
        }

        val problems = task.validate()
        if (problems.isNotEmpty()) return fail(CapMonsterError.INVALID_PARAMS, problems.joinToString("، "))
        val cfg = settingsStore.settings.value
        if (!cfg.enabled) return fail(CapMonsterError.DISABLED)
        if (host !in cfg.authorizedHosts) return fail(CapMonsterError.SITE_NOT_AUTHORIZED)
        val key = keyStore.load() ?: return fail(CapMonsterError.NO_API_KEY)
        if (clock() < cooldownUntil) return fail(CapMonsterError.COOLDOWN)

        val guardKey = "${context.profileId}|${context.appointmentRequestId}|${task.typeName}|$host"
        if (!tryAcquire(guardKey)) return fail(CapMonsterError.DUPLICATE_REQUEST)

        try {
            move(RequestStatus.SENDING)
            val created = when (val a = safeCall { api.createTask(CreateTaskRequest(key, task.toJson())) }) {
                is Attempt.Err -> return fail(a.error, a.message)
                is Attempt.Ok -> a.value
            }
            if (created.errorId != 0) {
                val e = CapMonsterError.fromApiCode(created.errorCode)
                applyCooldown(e)
                return fail(e)
            }
            if (created.taskId <= 0L) return fail(CapMonsterError.MALFORMED_RESPONSE)

            val taskId = created.taskId
            move(RequestStatus.WAITING, taskId = taskId)

            return when (val end = withTimeoutOrNull(timeoutMs) { pollLoop(key, taskId) }) {
                null, PollEnd.Exhausted -> fail(CapMonsterError.TIMEOUT, status = RequestStatus.TIMEOUT)
                is PollEnd.Failed -> fail(end.error, end.message)
                is PollEnd.Ready -> {
                    val solution = end.response.solution
                    if (solution == null) {
                        fail(CapMonsterError.MALFORMED_RESPONSE)
                    } else {
                        move(RequestStatus.SUCCEEDED, cost = end.response.cost)
                        SolveOutcome.Success(record.id, taskId, solution, end.response.cost)
                    }
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { move(RequestStatus.CANCELLED, error = CapMonsterError.CANCELLED) }
            throw e
        } finally {
            release(guardKey)
        }
    }

    private sealed interface PollEnd {
        data class Ready(val response: GetTaskResultResponse) : PollEnd
        data class Failed(val error: CapMonsterError, val message: String) : PollEnd
        data object Exhausted : PollEnd
    }

    private suspend fun pollLoop(key: String, taskId: Long): PollEnd {
        delay(polling.firstDelayMs)
        var polls = 0
        var transient = 0
        while (true) {
            if (polls >= polling.maxPolls) return PollEnd.Exhausted
            polls++
            when (val a = safeCall { api.getTaskResult(GetTaskResultRequest(key, taskId)) }) {
                is Attempt.Err -> {
                    transient++
                    if (transient >= polling.maxConsecutiveTransientErrors) return PollEnd.Failed(a.error, a.message)
                }
                is Attempt.Ok -> {
                    transient = 0
                    val r = a.value
                    if (r.errorId != 0) {
                        val e = CapMonsterError.fromApiCode(r.errorCode)
                        // CAPTCHA_NOT_READY is documented as "retry later", not as a failure.
                        if (e != CapMonsterError.CAPTCHA_NOT_READY) {
                            applyCooldown(e)
                            return PollEnd.Failed(e, e.message)
                        }
                    } else if (r.status == "ready") {
                        return PollEnd.Ready(r)
                    }
                }
            }
            delay(polling.intervalMs)
        }
    }

    // ---------- helpers ----------

    private fun applyCooldown(e: CapMonsterError) {
        if (e.cooldownMs > 0) cooldownUntil = clock() + e.cooldownMs
    }

    private fun tryAcquire(k: String): Boolean = synchronized(inFlight) { inFlight.add(k) }
    private fun release(k: String) = synchronized(inFlight) { inFlight.remove(k) }

    private sealed interface Attempt<out T> {
        data class Ok<T>(val value: T) : Attempt<T>
        data class Err(val error: CapMonsterError, val message: String) : Attempt<Nothing>
    }

    private suspend fun <T> safeCall(block: suspend () -> T): Attempt<T> = try {
        Attempt.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        Attempt.Err(CapMonsterError.HTTP_ERROR, "${CapMonsterError.HTTP_ERROR.message} (کد ${e.code()})")
    } catch (e: SocketTimeoutException) {
        Attempt.Err(CapMonsterError.NETWORK_TIMEOUT, CapMonsterError.NETWORK_TIMEOUT.message)
    } catch (e: IOException) {
        Attempt.Err(CapMonsterError.NETWORK, CapMonsterError.NETWORK.message)
    } catch (e: SerializationException) {
        Attempt.Err(CapMonsterError.MALFORMED_RESPONSE, CapMonsterError.MALFORMED_RESPONSE.message)
    }
}
