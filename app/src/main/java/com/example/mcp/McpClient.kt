package com.example.mcp

import com.example.data.McpServerConfig
import com.example.data.McpTool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class McpClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val requestCounter = AtomicInteger(1)
    private val sessionIds = ConcurrentHashMap<String, String>()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun listTools(server: McpServerConfig, forceReinitialize: Boolean = false): List<McpTool> =
        withContext(Dispatchers.IO) {
            validateHttpsUrl(server.url)
            if (forceReinitialize) {
                sessionIds.remove(server.id)
            }
            ensureInitialized(server)

            val tools = mutableListOf<McpTool>()
            var cursor: String? = null
            do {
                val params = JSONObject().apply {
                    if (!cursor.isNullOrBlank()) put("cursor", cursor)
                }
                val response = sendRpcWithSessionRetry(server, "tools/list", params)
                val result = response.optJSONObject("result")
                    ?: throw IOException("Missing result in tools/list response")
                val toolsArray = result.optJSONArray("tools") ?: JSONArray()
                for (i in 0 until toolsArray.length()) {
                    val toolObj = toolsArray.getJSONObject(i)
                    val schemaObj = toolObj.optJSONObject("inputSchema") ?: JSONObject()
                    tools.add(
                        McpTool(
                            serverName = server.name,
                            name = toolObj.optString("name"),
                            description = toolObj.optString("description"),
                            inputSchemaJson = schemaObj.toString(),
                        )
                    )
                }
                cursor = result.optString("nextCursor", "").takeIf { it.isNotBlank() }
            } while (cursor != null)

            tools
        }

    suspend fun callTool(
        server: McpServerConfig,
        toolName: String,
        argsJson: String,
    ): String = withContext(Dispatchers.IO) {
        validateHttpsUrl(server.url)
        ensureInitialized(server)

        val arguments = if (argsJson.isBlank()) {
            JSONObject()
        } else {
            try {
                JSONObject(argsJson)
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid tool arguments JSON: ${e.message}")
            }
        }

        val params = JSONObject()
            .put("name", toolName)
            .put("arguments", arguments)

        val response = sendRpcWithSessionRetry(server, "tools/call", params)
        val result = response.opt("result")
            ?: throw IOException("Missing result in tools/call response")
        result.toString()
    }

    fun clearSession(serverId: String) {
        sessionIds.remove(serverId)
    }

    private fun ensureInitialized(server: McpServerConfig) {
        if (sessionIds.containsKey(server.id)) return
        initializeSession(server)
    }

    private fun initializeSession(server: McpServerConfig) {
        sessionIds.remove(server.id)
        val initParams = JSONObject()
            .put("protocolVersion", PROTOCOL_VERSION)
            .put("capabilities", JSONObject())
            .put(
                "clientInfo",
                JSONObject()
                    .put("name", "DeepSeek MCP")
                    .put("version", "1.0.0"),
            )
        sendJsonRpcRequest(server, "initialize", initParams)
        sendInitializedNotification(server)
    }

    private fun sendRpcWithSessionRetry(
        server: McpServerConfig,
        method: String,
        params: JSONObject,
    ): JSONObject {
        return try {
            sendJsonRpcRequest(server, method, params)
        } catch (e: SessionExpiredException) {
            initializeSession(server)
            sendJsonRpcRequest(server, method, params)
        }
    }

    private fun sendInitializedNotification(server: McpServerConfig) {
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("method", "notifications/initialized")

        val request = buildPostRequest(server, payload.toString())
        httpClient.newCall(request).execute().use { response ->
            response.header(HEADER_SESSION_ID)?.takeIf { it.isNotBlank() }?.let {
                sessionIds[server.id] = it
            }
            if (!response.isSuccessful && response.code != 202 && response.code != 204) {
                val errBody = response.body?.string().orEmpty().take(200)
                throw IOException("Initialized notification failed (HTTP ${response.code}): $errBody")
            }
        }
    }

    private fun sendJsonRpcRequest(
        server: McpServerConfig,
        method: String,
        params: JSONObject,
    ): JSONObject {
        val id = requestCounter.getAndIncrement()
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("method", method)
            .put("params", params)

        val request = buildPostRequest(server, payload.toString())
        httpClient.newCall(request).execute().use { response ->
            response.header(HEADER_SESSION_ID)?.takeIf { it.isNotBlank() }?.let {
                sessionIds[server.id] = it
            }

            val bodyText = response.body?.string().orEmpty()
            if ((response.code == 404 || response.code == 400) && sessionIds.containsKey(server.id)) {
                throw SessionExpiredException("HTTP ${response.code}: $bodyText")
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${bodyText.take(300).ifBlank { response.message }}")
            }
            if (bodyText.isBlank()) {
                throw IOException("Empty response from server for $method")
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val rpcObj = if (contentType.contains("text/event-stream") || isSsePayload(bodyText)) {
                parseSseJsonRpc(bodyText, id)
            } else {
                JSONObject(bodyText)
            }

            rpcObj.optJSONObject("error")?.let { err ->
                val msg = err.optString("message", "Unknown MCP JSON-RPC error")
                val code = err.optInt("code", -1)
                throw IOException("MCP error ($code): $msg")
            }
            return rpcObj
        }
    }

    private fun buildPostRequest(server: McpServerConfig, jsonBody: String): Request {
        val builder = Request.Builder()
            .url(server.url.trim())
            .post(jsonBody.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")

        if (server.bearerToken.isNotBlank()) {
            builder.header("Authorization", "Bearer ${server.bearerToken.trim()}")
        }
        sessionIds[server.id]?.let { sessionId ->
            builder.header(HEADER_SESSION_ID, sessionId)
        }
        return builder.build()
    }

    private fun isSsePayload(body: String): Boolean {
        val trimmed = body.trimStart()
        return trimmed.startsWith("event:") || trimmed.startsWith("data:")
    }

    private fun parseSseJsonRpc(sseBody: String, expectedId: Int): JSONObject {
        val candidates = mutableListOf<JSONObject>()
        val dataBuffer = StringBuilder()

        fun flushEvent() {
            val payload = dataBuffer.toString().trim()
            dataBuffer.setLength(0)
            if (payload.isBlank() || payload == "[DONE]") return
            try {
                candidates.add(JSONObject(payload))
            } catch (_: Exception) {
                // Ignore non-JSON SSE events such as endpoint/keepalive pings.
            }
        }

        sseBody.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            when {
                line.isEmpty() -> flushEvent()
                line.startsWith("data:") -> {
                    if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                    dataBuffer.append(line.removePrefix("data:").trimStart())
                }
            }
        }
        flushEvent()

        return candidates.firstOrNull { it.optInt("id", Int.MIN_VALUE) == expectedId }
            ?: candidates.lastOrNull { it.has("result") || it.has("error") }
            ?: throw IOException("No valid JSON-RPC message found in SSE stream")
    }

    private fun validateHttpsUrl(url: String) {
        if (!url.trim().startsWith("https://", ignoreCase = true)) {
            throw IllegalArgumentException("Only HTTPS MCP server URLs are allowed")
        }
    }

    private class SessionExpiredException(message: String) : IOException(message)

    companion object {
        private const val PROTOCOL_VERSION = "2025-03-26"
        private const val HEADER_SESSION_ID = "Mcp-Session-Id"

        fun toolsToJson(tools: List<McpTool>): String {
            val array = JSONArray()
            for (tool in tools) {
                val schemaObj = try {
                    JSONObject(tool.inputSchemaJson)
                } catch (_: Exception) {
                    JSONObject()
                }
                val item = JSONObject()
                    .put("serverName", tool.serverName)
                    .put("name", tool.name)
                    .put("description", tool.description)
                    .put("inputSchema", schemaObj)
                array.put(item)
            }
            return array.toString()
        }

        fun buildSystemPromptText(tools: List<McpTool>): String {
            val sb = StringBuilder()
            sb.appendLine("You have access to external MCP tools.")
            sb.appendLine("To call a tool, output a single block in your reply using this exact format:")
            sb.appendLine("""<mcp_call>{"server":"SERVER_NAME","tool":"TOOL_NAME","args":{...}}</mcp_call>""")
            sb.appendLine("Wait for the tool result before continuing.")
            sb.appendLine()
            if (tools.isEmpty()) {
                sb.appendLine("No MCP tools are currently available.")
            } else {
                sb.appendLine("Available tools:")
                for (tool in tools) {
                    sb.appendLine("- Server: ${tool.serverName}")
                    sb.appendLine("  Tool: ${tool.name}")
                    if (tool.description.isNotBlank()) {
                        sb.appendLine("  Description: ${tool.description}")
                    }
                    sb.appendLine("  Input Schema: ${tool.inputSchemaJson}")
                }
            }
            return sb.toString().trim()
        }
    }
}
