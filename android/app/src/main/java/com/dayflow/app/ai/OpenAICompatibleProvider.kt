package com.dayflow.app.ai

import com.dayflow.app.domain.model.DayflowAnalysisResult
import com.dayflow.app.domain.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.Base64

/**
 * Any OpenAI-compatible Chat Completions endpoint: OpenAI, OpenRouter, Groq,
 * or a local Ollama / LM Studio server (e.g. http://10.0.2.2:11434/v1).
 * Images are sent inline; PDFs and audio arrive here already converted to text.
 */
class OpenAICompatibleProvider : AIProvider {
    override val name: String = "OpenAI-compatible"

    override suspend fun analyze(
        type: SourceType,
        rawInput: String?,
        mediaBytes: ByteArray?,
        mimeType: String?,
        apiKey: String,
        modelOverride: String,
        context: AnalysisContext
    ): DayflowAnalysisResult = withContext(Dispatchers.IO) {
        val base = endpoint(context.baseUrl)
            ?: return@withContext CloudPrompt.error(type, rawInput, name, INVALID_URL)
        val key = GeminiProvider.sanitizeApiKey(apiKey)
        val question = JSONObject().put("type", "text").put("text", rawInput?.ifBlank { null } ?: "Organize this.")
        val user = JSONArray().put(question)
        val hasImage = mediaBytes != null && mimeType?.startsWith("image/") == true
        if (hasImage) {
            val dataUrl = "data:$mimeType;base64," + Base64.getEncoder().encodeToString(mediaBytes)
            user.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl)))
        }
        val message = JSONObject().put("role", "user").put("content", user)
        val body = JSONObject()
            .put("model", validModel(modelOverride))
            .put("temperature", 0.1)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", CloudPrompt.system(context)))
                .put(message))
            .put("response_format", JSONObject().put("type", "json_object"))
        try {
            var (code, text) = send(base, body, key)
            // LM Studio rejects "json_object"; the prompt already asks for JSON.
            if (code == 400 && "response_format" in text) {
                body.remove("response_format")
                send(base, body, key).let { code = it.first; text = it.second }
            }
            // Text-only models reject images; the text read on the device is still useful.
            if ((code == 400 || code == 500) && hasImage && !rawInput.isNullOrBlank()) {
                message.put("content", JSONArray().put(question))
                send(base, body, key).let { code = it.first; text = it.second }
            }
            if (code !in 200..299) {
                return@withContext CloudPrompt.error(type, rawInput, name, GeminiProvider.sanitizeError("HTTP $code: ${text.take(300)}", key))
            }
            CloudPrompt.parse(answer(text), type, rawInput, context)
        } catch (e: Exception) {
            CloudPrompt.error(type, rawInput, name, GeminiProvider.sanitizeError(e.message, key))
        }
    }

    suspend fun complete(prompt: String, apiKey: String, model: String, baseUrl: String): String? = withContext(Dispatchers.IO) {
        val base = endpoint(baseUrl) ?: return@withContext null
        val key = GeminiProvider.sanitizeApiKey(apiKey)
        val body = JSONObject()
            .put("model", validModel(model))
            .put("temperature", 0.1)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        runCatching {
            val (code, text) = send(base, body, key)
            if (code !in 200..299) null else CloudPrompt.stripThinking(answer(text))
        }.getOrNull()
    }

    private fun send(base: String, body: JSONObject, key: String) = CloudPrompt.post(
        "$base/chat/completions", body,
        if (key.isNotBlank()) mapOf("Authorization" to "Bearer $key") else emptyMap(), timeoutMs = 180_000
    )

    private fun answer(response: String) = JSONObject(response).getJSONArray("choices").getJSONObject(0)
        .getJSONObject("message").optString("content")

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_MODEL = "gpt-4o-mini"
        private const val INVALID_URL = "Invalid base URL: it must start with http:// or https://"

        /** Ollama ids contain ':' and gateway ids '/'. */
        fun validModel(raw: String) = raw.trim().takeIf { it.matches(Regex("^[a-zA-Z0-9._:/@-]{1,100}$")) } ?: DEFAULT_MODEL

        /** API root for a user-typed URL, or null without a scheme (never guess: the key could go out unencrypted). */
        fun endpoint(override: String): String? {
            val url = override.trim().trimEnd('/').removeSuffix("/chat/completions").ifBlank { DEFAULT_BASE_URL }
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
            // A bare host like http://192.168.1.10:11434 needs the /v1 prefix.
            return if (runCatching { URL(url).path }.getOrNull() == "") "$url/v1" else url
        }
    }
}
