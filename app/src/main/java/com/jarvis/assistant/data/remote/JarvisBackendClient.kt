package com.jarvis.assistant.data.remote

import com.jarvis.assistant.data.local.BackendConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

sealed interface BackendResult {
    data class Success(val reply: String, val sessionId: String) : BackendResult
    data object Unauthorized : BackendResult
    data class ValidationError(val message: String) : BackendResult
    data class ServerError(val code: Int, val message: String) : BackendResult
    data class NetworkError(val message: String) : BackendResult
}

interface JarvisBackendClient {
    suspend fun sendCommand(config: BackendConfig, message: String): BackendResult
    suspend fun testConnection(config: BackendConfig): BackendResult
}

/**
 * Zero-dependency HTTPS client communicating with the Mini Jarvis n8n webhook.
 *
 * Uses strict HTTPS enforcement and explicit timeouts so the mobile UI
 * never hangs indefinitely during slow LLM or Sheets calls.
 */
class HttpJarvisBackendClient : JarvisBackendClient {

    override suspend fun sendCommand(config: BackendConfig, message: String): BackendResult {
        val body = JSONObject()
            .put("message", message)
            .put("sessionId", config.sessionId)
            .toString()
        return executePost(config, body)
    }

    /**
     * Zero-cost auth & reachability probe: sends an empty JSON body `{}`.
     * The n8n workflow validates auth first (401 on bad key) and then returns
     * 400 validation_error without invoking the LLM or modifying Google Sheets.
     */
    override suspend fun testConnection(config: BackendConfig): BackendResult =
        executePost(config, "{}")

    private suspend fun executePost(config: BackendConfig, jsonBody: String): BackendResult =
        withContext(Dispatchers.IO) {
            val trimmedUrl = config.endpointUrl.trim()
            if (!trimmedUrl.startsWith("https://")) {
                return@withContext BackendResult.NetworkError("Endpoint URL must start with https://")
            }
            if (config.authToken.isBlank()) {
                return@withContext BackendResult.Unauthorized
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(trimmedUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 120_000
                    instanceFollowRedirects = false
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty(config.headerName.trim(), config.authToken.trim())
                }

                connection.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val rawBody = stream?.use {
                    val buf = CharArray(4096)
                    val sb = StringBuilder()
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                        while (sb.length < 2 * 1024 * 1024) {
                            val n = reader.read(buf)
                            if (n <= 0) break
                            sb.append(buf, 0, n)
                        }
                    }
                    sb.toString()
                }.orEmpty()

                when {
                    code in 200..299 -> parseSuccess(rawBody, config.sessionId)
                    code == HttpURLConnection.HTTP_UNAUTHORIZED ||
                        code == HttpURLConnection.HTTP_FORBIDDEN -> BackendResult.Unauthorized
                    code == HttpURLConnection.HTTP_BAD_REQUEST -> {
                        val msg = extractErrorMessage(rawBody) ?: "Invalid request body."
                        BackendResult.ValidationError(msg)
                    }
                    else -> {
                        val msg = extractErrorMessage(rawBody) ?: "Backend returned HTTP $code."
                        BackendResult.ServerError(code, msg)
                    }
                }
            } catch (e: java.net.SocketTimeoutException) {
                BackendResult.NetworkError("Mini Jarvis took too long to respond (timeout).")
            } catch (e: Exception) {
                BackendResult.NetworkError(e.message ?: "Unable to reach Jarvis backend.")
            } finally {
                connection?.disconnect()
            }
        }

    private fun parseSuccess(rawBody: String, fallbackSessionId: String): BackendResult {
        if (rawBody.isBlank()) {
            return BackendResult.ServerError(502, "Backend returned an empty response.")
        }
        return runCatching {
            val json = JSONObject(rawBody)
            val reply = json.optString("reply")
                .ifBlank { json.optString("output") }
                .trim()
            if (reply.isBlank()) {
                BackendResult.ServerError(502, "Backend reply was empty.")
            } else {
                val sid = json.optString("sessionId").ifBlank { fallbackSessionId }
                BackendResult.Success(reply = reply, sessionId = sid)
            }
        }.getOrElse {
            BackendResult.ServerError(502, "Unexpected response format from backend.")
        }
    }

    private fun extractErrorMessage(rawBody: String): String? = runCatching {
        if (rawBody.isBlank()) return null
        JSONObject(rawBody).optString("message").takeIf { it.isNotBlank() }
    }.getOrNull()
}
