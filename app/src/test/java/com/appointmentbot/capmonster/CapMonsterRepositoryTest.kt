package com.appointmentbot.capmonster

import com.appointmentbot.capmonster.api.CreateTaskResponse
import com.appointmentbot.capmonster.api.GetBalanceResponse
import com.appointmentbot.capmonster.api.GetTaskResultResponse
import com.appointmentbot.capmonster.data.CapMonsterRepository
import com.appointmentbot.capmonster.data.CapMonsterSettings
import com.appointmentbot.capmonster.model.CapMonsterError
import com.appointmentbot.capmonster.model.ConnectionResult
import com.appointmentbot.capmonster.model.PollingConfig
import com.appointmentbot.capmonster.model.RequestContext
import com.appointmentbot.capmonster.model.RequestStatus
import com.appointmentbot.capmonster.model.SolveOutcome
import com.appointmentbot.capmonster.model.TurnstileTask
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CapMonsterRepositoryTest {
    private val secretKey = "SECRET-API-KEY-123"
    private val ctx = RequestContext("profile-1", "request-1")
    private val task = TurnstileTask("https://example.com/book", "site-key")

    private class Env(
        val api: FakeApi = FakeApi(),
        val keys: InMemoryKeyStore,
        val settings: InMemorySettings,
        val history: InMemoryHistory = InMemoryHistory(),
        val repo: CapMonsterRepository,
    )

    private fun TestScope.env(
        key: String? = secretKey,
        settings: CapMonsterSettings = CapMonsterSettings(enabled = true, authorizedHosts = setOf("example.com")),
        polling: PollingConfig = PollingConfig(firstDelayMs = 10, intervalMs = 10, maxPolls = 50),
    ): Env {
        val api = FakeApi()
        val keys = InMemoryKeyStore(key)
        val store = InMemorySettings(settings)
        val history = InMemoryHistory()
        var n = 0
        val repo = CapMonsterRepository(api, keys, store, history, polling, clock = { testScheduler.currentTime }, newId = { "rec-${++n}" })
        return Env(api, keys, store, history, repo)
    }

    private fun ready() = GetTaskResultResponse(
        errorId = 0, status = "ready", cost = 0.0013,
        solution = buildJsonObject { put("token", "TOKEN-VALUE"); put("userAgent", "UA") },
    )

    @Test fun successFlowRecordsEveryStatusAndHidesSecrets() = runTest {
        val e = env()
        var polls = 0
        e.api.onResult = { if (++polls < 3) GetTaskResultResponse(errorId = 0, status = "processing") else ready() }

        val out = e.repo.solve(ctx, task)

        assertTrue(out is SolveOutcome.Success)
        out as SolveOutcome.Success
        assertEquals("TOKEN-VALUE", out.token)
        assertEquals(123L, out.taskId)
        assertFalse(out.toString().contains("TOKEN-VALUE"))
        val rec = e.history.snapshot.single()
        assertEquals(RequestStatus.SUCCEEDED, rec.status)
        assertEquals(listOf(RequestStatus.READY, RequestStatus.SENDING, RequestStatus.WAITING, RequestStatus.SUCCEEDED), rec.transitions.map { it.status })
        assertEquals(0.0013, rec.cost!!, 1e-9)
        assertEquals("profile-1", rec.profileId)
        assertEquals("request-1", rec.appointmentRequestId)
        val dump = rec.toString()
        assertFalse(dump.contains(secretKey)); assertFalse(dump.contains("TOKEN-VALUE"))
        // The key is sent to the API (that is its purpose) but only inside the request body.
        assertEquals(secretKey, e.api.createCalls.single().clientKey)
    }

    @Test fun apiErrorOnCreateIsRecordedAsFailed() = runTest {
        val e = env()
        e.api.onCreate = { CreateTaskResponse(errorId = 1, errorCode = "ERROR_ZERO_BALANCE") }
        val out = e.repo.solve(ctx, task)
        assertEquals(CapMonsterError.ZERO_BALANCE, (out as SolveOutcome.Failure).error)
        val rec = e.history.snapshot.single()
        assertEquals(RequestStatus.FAILED, rec.status)
        assertEquals("ERROR_ZERO_BALANCE", rec.errorCode)
        assertEquals(0, e.api.resultCalls)
    }

    @Test fun overallTimeoutIsRecordedAsTimeout() = runTest {
        val e = env()
        val out = e.repo.solve(ctx, task, timeoutMs = 100)
        assertEquals(CapMonsterError.TIMEOUT, (out as SolveOutcome.Failure).error)
        assertEquals(RequestStatus.TIMEOUT, e.history.snapshot.single().status)
    }

    @Test fun pollLimitIsRespected() = runTest {
        val e = env(polling = PollingConfig(firstDelayMs = 1, intervalMs = 1, maxPolls = 5))
        val out = e.repo.solve(ctx, task, timeoutMs = 1_000_000)
        assertEquals(CapMonsterError.TIMEOUT, (out as SolveOutcome.Failure).error)
        assertEquals(5, e.api.resultCalls)
    }

    @Test fun repeatedNetworkErrorsWhilePollingFail() = runTest {
        val e = env()
        e.api.onResult = { throw IOException("boom") }
        val out = e.repo.solve(ctx, task)
        assertEquals(CapMonsterError.NETWORK, (out as SolveOutcome.Failure).error)
        assertEquals(3, e.api.resultCalls)
    }

    @Test fun notReadyErrorCodeKeepsPolling() = runTest {
        val e = env()
        var n = 0
        e.api.onResult = { if (++n < 2) GetTaskResultResponse(errorId = 1, errorCode = "CAPTCHA_NOT_READY") else ready() }
        assertTrue(e.repo.solve(ctx, task) is SolveOutcome.Success)
    }

    @Test fun siteNotAuthorizedSendsNothing() = runTest {
        val e = env(settings = CapMonsterSettings(enabled = true, authorizedHosts = emptySet()))
        val out = e.repo.solve(ctx, task)
        assertEquals(CapMonsterError.SITE_NOT_AUTHORIZED, (out as SolveOutcome.Failure).error)
        assertTrue(e.api.createCalls.isEmpty())
        assertEquals(RequestStatus.FAILED, e.history.snapshot.single().status)
    }

    @Test fun disabledAndMissingKeySendNothing() = runTest {
        val off = env(settings = CapMonsterSettings(enabled = false, authorizedHosts = setOf("example.com")))
        assertEquals(CapMonsterError.DISABLED, (off.repo.solve(ctx, task) as SolveOutcome.Failure).error)
        val noKey = env(key = null)
        assertEquals(CapMonsterError.NO_API_KEY, (noKey.repo.solve(ctx, task) as SolveOutcome.Failure).error)
        assertTrue(off.api.createCalls.isEmpty() && noKey.api.createCalls.isEmpty())
    }

    @Test fun invalidParamsAreRejectedBeforeSending() = runTest {
        val e = env()
        val bad = e.repo.solve(ctx, TurnstileTask("nope", ""))
        assertEquals(CapMonsterError.INVALID_PARAMS, (bad as SolveOutcome.Failure).error)
        val noProfile = e.repo.solve(RequestContext(" ", "r"), task)
        assertEquals(CapMonsterError.INVALID_PARAMS, (noProfile as SolveOutcome.Failure).error)
        assertTrue(e.api.createCalls.isEmpty())
    }

    @Test fun duplicateRequestIsBlockedWhileFirstIsRunning() = runTest {
        val e = env()
        val gate = CompletableDeferred<Unit>()
        e.api.onResult = { gate.await(); ready() }
        val first = async { e.repo.solve(ctx, task) }
        runCurrent()
        val second = e.repo.solve(ctx, task)
        assertEquals(CapMonsterError.DUPLICATE_REQUEST, (second as SolveOutcome.Failure).error)
        // A different profile is independent and is not blocked as a duplicate.
        assertEquals(1, e.api.createCalls.size)
        gate.complete(Unit)
        assertTrue(first.await() is SolveOutcome.Success)
        // After completion the same request may run again.
        assertTrue(e.repo.solve(ctx, task) is SolveOutcome.Success)
    }

    @Test fun rateLimitErrorStartsCooldown() = runTest {
        val e = env()
        e.api.onCreate = { CreateTaskResponse(errorId = 1, errorCode = "ERROR_TOO_MUCH_REQUESTS") }
        assertEquals(CapMonsterError.TOO_MUCH_REQUESTS, (e.repo.solve(ctx, task) as SolveOutcome.Failure).error)
        val again = e.repo.solve(RequestContext("profile-2", "request-9"), task)
        assertEquals(CapMonsterError.COOLDOWN, (again as SolveOutcome.Failure).error)
        assertEquals(1, e.api.createCalls.size)
    }

    @Test fun cancellationIsRecordedAndReleasesGuard() = runTest {
        val e = env()
        e.api.onResult = { awaitCancellation() }
        val job = launch { e.repo.solve(ctx, task) }
        runCurrent()
        job.cancelAndJoin()
        assertEquals(RequestStatus.CANCELLED, e.history.snapshot.single().status)
        e.api.onResult = { ready() }
        assertTrue(e.repo.solve(ctx, task) is SolveOutcome.Success)
    }

    @Test fun connectionCheckReturnsBalanceOrMappedError() = runTest {
        val e = env()
        assertEquals(ConnectionResult.Connected(5.5), e.repo.checkConnection())
        e.api.onBalance = { GetBalanceResponse(errorId = 1, errorCode = "ERROR_KEY_DOES_NOT_EXIST") }
        val failed = e.repo.checkConnection() as ConnectionResult.Failed
        assertEquals(CapMonsterError.KEY_DOES_NOT_EXIST, failed.error)
        e.api.onBalance = { throw IOException() }
        assertEquals(CapMonsterError.NETWORK, (e.repo.checkConnection() as ConnectionResult.Failed).error)
        assertEquals(CapMonsterError.NO_API_KEY, (env(key = null).repo.checkConnection() as ConnectionResult.Failed).error)
    }

    @Test fun keyAndHostManagement() = runTest {
        val e = env(key = null, settings = CapMonsterSettings())
        assertFalse(e.repo.saveApiKey("  "))
        assertFalse(e.repo.saveApiKey("has space"))
        assertTrue(e.repo.saveApiKey(" abc123 "))
        assertEquals("abc123", e.keys.load())
        assertTrue(e.repo.authorizeHost("https://Example.com/x"))
        assertFalse(e.repo.authorizeHost("localhost"))
        assertEquals(setOf("example.com"), e.settings.settings.value.authorizedHosts)
        e.repo.setEnabled(true)
        e.repo.deleteApiKey()
        assertFalse(e.repo.hasApiKey())
        assertFalse(e.settings.settings.value.enabled)
        e.repo.revokeHost("example.com")
        assertTrue(e.settings.settings.value.authorizedHosts.isEmpty())
        assertNotNull(e.repo)
    }
}
