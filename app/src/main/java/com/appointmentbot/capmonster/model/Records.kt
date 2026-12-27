package com.appointmentbot.capmonster.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

enum class RequestStatus { READY, SENDING, WAITING, SUCCEEDED, FAILED, TIMEOUT, CANCELLED }

@Serializable
data class StatusChange(val status: RequestStatus, val at: Long)

@Serializable
data class CaptchaRequestRecord(
    val id: String,
    val profileId: String,
    val appointmentRequestId: String,
    val taskType: String,
    val websiteHost: String,
    val taskId: Long? = null,
    val status: RequestStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val cost: Double? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val transitions: List<StatusChange> = emptyList(),
)

data class RequestContext(val profileId: String, val appointmentRequestId: String)

data class PollingConfig(
    val firstDelayMs: Long = 2_000,
    val intervalMs: Long = 3_000,
    val maxPolls: Int = 100,
    val maxConsecutiveTransientErrors: Int = 3,
)

sealed interface SolveOutcome {
    data class Success(
        val recordId: String,
        val taskId: Long,
        val solution: JsonObject,
        val cost: Double?,
    ) : SolveOutcome {
        /**
         * CapMonster fields:
         * - Turnstile: solution.token
         * - reCAPTCHA v2: solution.gRecaptchaResponse
         */
        val token: String?
            get() = solution["token"]?.jsonPrimitive?.contentOrNull
                ?: solution["gRecaptchaResponse"]?.jsonPrimitive?.contentOrNull
                ?: solution["g-recaptcha-response"]?.jsonPrimitive?.contentOrNull

        val userAgent: String? get() = solution["userAgent"]?.jsonPrimitive?.contentOrNull
        override fun toString() = "Success(recordId=$recordId, taskId=$taskId, cost=$cost, solution=<redacted>)"
    }

    data class Failure(
        val recordId: String?,
        val error: CapMonsterError,
        val message: String,
    ) : SolveOutcome
}

sealed interface ConnectionResult {
    data class Connected(val balance: Double) : ConnectionResult
    data class Failed(val error: CapMonsterError, val message: String) : ConnectionResult
}
