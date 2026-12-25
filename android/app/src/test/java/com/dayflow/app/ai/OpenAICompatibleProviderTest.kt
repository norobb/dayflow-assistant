package com.dayflow.app.ai

import com.dayflow.app.domain.model.SourceType
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class OpenAICompatibleProviderTest {

    private class Request(val path: String, val headers: List<String>, val body: JSONObject)

    /** Minimal HTTP server: answers with the queued (status, body) pairs and records requests. */
    private val server = ServerSocket(0)
    private val requests = mutableListOf<Request>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val url = "http://127.0.0.1:${server.localPort}"
    private val provider = OpenAICompatibleProvider()

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) server.accept().use { socket ->
                    val input = socket.getInputStream().buffered()
                    val path = line(input).split(" ")[1]
                    val headers = generateSequence { line(input).ifEmpty { null } }.toList()
                    val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val bytes = ByteArray(length)
                    var read = 0
                    while (read < length) read += input.read(bytes, read, length - read)
                    requests += Request(path, headers, JSONObject(String(bytes)))
                    val (code, body) = replies.removeFirst()
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 $code X\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray())
                    out.flush()
                }
            }
        }
    }

    @Test
    fun quantizationSuffixStaysInTheModelId() {
        val id = "google/gemma-4-26b-a4b@q4_k_m"
        assertEquals(id, OpenAICompatibleProvider.validModel(id))
        assertEquals(id, ClaudeProvider.validModel(id))
    }

    @After
    fun tearDown() = server.close()

    private fun line(input: InputStream) = buildString {
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) append(c.toChar())
        }
    }

    private fun ok(content: String) = 200 to JSONObject().put(
        "choices", listOf(mapOf("message" to mapOf("content" to content)))
    ).toString()

    private val task = """{"tasks":[{"title":"Buy milk"}]}"""

    private fun analyze(key: String = "", model: String = "llama3.2:3b", text: String = "Buy milk", image: Boolean = false) = runBlocking {
        provider.analyze(
            SourceType.MESSAGE, text, if (image) byteArrayOf(1, 2, 3) else null, if (image) "image/png" else null,
            key, model, AnalysisContext(baseUrl = url)
        )
    }

    @Test
    fun endpointVariants() {
        val e = OpenAICompatibleProvider::endpoint
        assertEquals("http://host:11434/v1", e("http://host:11434"))
        assertEquals("http://host:11434/v1", e(" http://host:11434/ "))
        assertEquals("http://host:11434/v1", e("http://host:11434/v1/chat/completions"))
        assertEquals("https://openrouter.ai/api/v1", e("https://openrouter.ai/api/v1/"))
        assertEquals(OpenAICompatibleProvider.DEFAULT_BASE_URL, e(""))
        assertNull(e("192.168.1.10:11434"))
    }

    @Test
    fun missingSchemeIsReported() {
        val result = runBlocking {
            provider.analyze(SourceType.MESSAGE, "x", context = AnalysisContext(baseUrl = "localhost:11434"))
        }
        assertTrue(result.errorMessage!!.contains("http://"))
    }

    @Test
    fun bareHostModelIdAndNoBearerWithoutKey() {
        replies += ok(task)
        assertEquals("Buy milk", analyze().tasks.single().title)
        val request = requests.single()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("llama3.2:3b", request.body.getString("model"))
        assertFalse(request.headers.any { it.startsWith("Authorization", true) })
    }

    @Test
    fun bearerWithKeyAndInvalidModelFallsBackForBothCalls() {
        replies += ok(task)
        replies += ok("done")
        analyze(key = "secret", model = "bad model?")
        runBlocking { provider.complete("hi", "secret", "bad model?", url) }
        requests.forEach {
            assertEquals(OpenAICompatibleProvider.DEFAULT_MODEL, it.body.getString("model"))
            assertTrue(it.headers.contains("Authorization: Bearer secret"))
        }
        assertEquals(2, requests.size)
    }

    @Test
    fun retriesWithoutResponseFormat() {
        replies += 400 to """{"error":"'response_format.type' must be 'json_schema' or 'text'"}"""
        replies += ok(task)
        assertFalse(analyze().hasError)
        assertTrue(requests[0].body.has("response_format"))
        assertFalse(requests[1].body.has("response_format"))
    }

    @Test
    fun retriesWithoutImage() {
        replies += 500 to "model does not support images"
        replies += ok(task)
        assertFalse(analyze(image = true).hasError)
        fun parts(i: Int) = requests[i].body.getJSONArray("messages").getJSONObject(1).getJSONArray("content").length()
        assertEquals(2, parts(0))
        assertEquals(1, parts(1))
    }

    @Test
    fun imageWithoutTextIsNotRetried() {
        replies += 400 to "no images"
        assertTrue(analyze(text = "", image = true).hasError)
        assertEquals(1, requests.size)
    }

    @Test
    fun unauthorizedIsNotRetried() {
        replies += 401 to "bad key"
        assertTrue(analyze(key = "secret", image = true).errorMessage!!.startsWith("HTTP 401"))
        assertEquals(1, requests.size)
    }

    @Test
    fun thinkingBlocksAreRemoved() {
        replies += ok("<think>maybe {this}</think>\n$task")
        replies += ok("<think>hmm</think>\nTap OK")
        assertEquals("Buy milk", analyze().tasks.single().title)
        assertEquals("Tap OK", runBlocking { provider.complete("hi", "", "m", url) })
    }
}
