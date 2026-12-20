package com.appointmentbot.capmonster.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit interface for the official CapMonster Cloud API.
 * Base URL: https://api.capmonster.cloud/  (JSON POST for every method)
 * Source: https://docs.capmonster.cloud/docs/api/methods/create-task/
 *         https://docs.capmonster.cloud/docs/api/methods/get-task-result/
 *         https://docs.capmonster.cloud/docs/api/methods/get-balance/
 */
interface CapMonsterApi {
    @POST("createTask")
    suspend fun createTask(@Body body: CreateTaskRequest): CreateTaskResponse

    @POST("getTaskResult")
    suspend fun getTaskResult(@Body body: GetTaskResultRequest): GetTaskResultResponse

    @POST("getBalance")
    suspend fun getBalance(@Body body: GetBalanceRequest): GetBalanceResponse
}

// toString() is overridden in every request type so the API key can never leak through logging.

@Serializable
data class CreateTaskRequest(val clientKey: String, val task: JsonObject) {
    override fun toString() = "CreateTaskRequest(clientKey=***, task=<redacted>)"
}

@Serializable
data class GetTaskResultRequest(val clientKey: String, val taskId: Long) {
    override fun toString() = "GetTaskResultRequest(clientKey=***, taskId=$taskId)"
}

@Serializable
data class GetBalanceRequest(val clientKey: String) {
    override fun toString() = "GetBalanceRequest(clientKey=***)"
}

/** errorId: 0 = no error, 1 = error (details in errorCode). */
@Serializable
data class CreateTaskResponse(
    val errorId: Int = 0,
    val errorCode: String? = null,
    val errorDescription: String? = null,
    val taskId: Long = 0,
)

/** status: "processing" or "ready"; solution is type-specific. */
@Serializable
data class GetTaskResultResponse(
    val errorId: Int = 0,
    val errorCode: String? = null,
    val errorDescription: String? = null,
    val status: String? = null,
    val cost: Double? = null,
    val solution: JsonObject? = null,
) {
    override fun toString() =
        "GetTaskResultResponse(errorId=$errorId, errorCode=$errorCode, status=$status, cost=$cost, solution=<redacted>)"
}

@Serializable
data class GetBalanceResponse(
    val errorId: Int = 0,
    val errorCode: String? = null,
    val errorDescription: String? = null,
    val balance: Double? = null,
)
