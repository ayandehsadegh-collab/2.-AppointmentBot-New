package com.appointmentbot.capmonster

import com.appointmentbot.capmonster.api.CapMonsterApiFactory
import com.appointmentbot.capmonster.api.CreateTaskRequest
import com.appointmentbot.capmonster.api.GetBalanceRequest
import com.appointmentbot.capmonster.api.GetTaskResultRequest
import com.appointmentbot.capmonster.model.TurnstileTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Checks wire format against the examples in the official docs. Uses real I/O, so runBlocking. */
class CapMonsterApiTest {
    private lateinit var server: MockWebServer
    private val api by lazy { CapMonsterApiFactory.create(baseUrl = server.url("/").toString()) }

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test fun createTaskSendsDocumentedBodyAndParsesTaskId() {
        server.enqueue(json("""{"errorId":0,"taskId":407533072}"""))
        val task = TurnstileTask("https://yourwebsite.com/page-with-turnstile", "your-website-key")
        val resp = runBlocking { api.createTask(CreateTaskRequest("API_KEY", task.toJson())) }
        assertEquals(407533072L, resp.taskId)
        assertEquals(0, resp.errorId)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/createTask", req.path)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("API_KEY", body["clientKey"]!!.jsonPrimitive.content)
        assertEquals("TurnstileTask", body["task"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test fun createTaskParsesErrorResponse() {
        server.enqueue(json("""{"errorId":1,"errorCode":"ERROR_ZERO_BALANCE","errorDescription":"x","taskId":0}"""))
        val resp = runBlocking { api.createTask(CreateTaskRequest("K", TurnstileTask("https://a.com", "k").toJson())) }
        assertEquals(1, resp.errorId)
        assertEquals("ERROR_ZERO_BALANCE", resp.errorCode)
    }

    @Test fun getTaskResultProcessingThenReady() {
        server.enqueue(json("""{"errorCode":null,"errorDescription":null,"errorId":0,"status":"processing"}"""))
        server.enqueue(json("""{"errorId":0,"cost":0.0013,"status":"ready","solution":{"userAgent":"UA","token":"TOKEN"}}"""))
        val first = runBlocking { api.getTaskResult(GetTaskResultRequest("K", 7)) }
        assertEquals("processing", first.status)
        assertNull(first.solution)
        val second = runBlocking { api.getTaskResult(GetTaskResultRequest("K", 7)) }
        assertEquals("ready", second.status)
        assertEquals(0.0013, second.cost!!, 1e-9)
        assertEquals("TOKEN", second.solution!!["token"]!!.jsonPrimitive.content)

        val req = server.takeRequest()
        assertEquals("/getTaskResult", req.path)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(7L, body["taskId"]!!.jsonPrimitive.content.toLong())
    }

    @Test fun getBalanceParsesBalance() {
        server.enqueue(json("""{"errorId":0,"balance":345.678}"""))
        val resp = runBlocking { api.getBalance(GetBalanceRequest("K")) }
        assertEquals(345.678, resp.balance!!, 1e-9)
        assertEquals("/getBalance", server.takeRequest().path)
    }

    @Test fun requestToStringsHideKey() {
        val texts = listOf(
            CreateTaskRequest("SECRET", TurnstileTask("https://a.com", "k").toJson()).toString(),
            GetTaskResultRequest("SECRET", 1).toString(),
            GetBalanceRequest("SECRET").toString(),
        )
        texts.forEach { assertFalse(it.contains("SECRET")) }
    }
}
