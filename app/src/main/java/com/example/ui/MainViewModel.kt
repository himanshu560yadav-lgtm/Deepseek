package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.data.McpServerConfig
import com.example.data.McpTool
import com.example.data.PendingToolApproval
import com.example.data.ServerTestStatus
import com.example.data.ToolsPermission
import com.example.mcp.McpClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class JsCallbackEvent(
    val requestId: String,
    val resultJson: String,
    val isError: Boolean,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppPreferencesRepository(application.applicationContext)
    private val mcpClient = McpClient()

    val savedPatchCode: StateFlow<String> = repository.patchCode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val servers: StateFlow<List<McpServerConfig>> = repository.servers
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _cachedTools = MutableStateFlow<List<McpTool>>(emptyList())
    val cachedTools: StateFlow<List<McpTool>> = _cachedTools.asStateFlow()

    private val _testStatuses = MutableStateFlow<Map<String, ServerTestStatus>>(emptyMap())
    val testStatuses: StateFlow<Map<String, ServerTestStatus>> = _testStatuses.asStateFlow()

    private val _pendingApprovals = MutableStateFlow<List<PendingToolApproval>>(emptyList())
    val pendingApprovals: StateFlow<List<PendingToolApproval>> = _pendingApprovals.asStateFlow()

    private val _jsCallbacks = MutableSharedFlow<JsCallbackEvent>(extraBufferCapacity = 32)
    val jsCallbacks: SharedFlow<JsCallbackEvent> = _jsCallbacks.asSharedFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            servers.collectLatest { currentServers ->
                refreshAllTools(currentServers, notifyJs = false)
            }
        }
    }

    fun savePatch(code: String) {
        viewModelScope.launch {
            repository.savePatch(code)
            _snackbarMessages.tryEmit("Patch saved")
        }
    }

    fun deletePatch() {
        viewModelScope.launch {
            repository.deletePatch()
            _snackbarMessages.tryEmit("Patch deleted")
        }
    }

    fun upsertServer(config: McpServerConfig) {
        viewModelScope.launch {
            val current = servers.value.toMutableList()
            val index = current.indexOfFirst { it.id == config.id }
            if (index >= 0) {
                current[index] = config
                mcpClient.clearSession(config.id)
            } else {
                current.add(config)
            }
            repository.saveServers(current)
            _testStatuses.update { it - config.id }
            _snackbarMessages.tryEmit("Server saved")
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            mcpClient.clearSession(serverId)
            val updated = servers.value.filterNot { it.id == serverId }
            repository.saveServers(updated)
            _testStatuses.update { it - serverId }
            _snackbarMessages.tryEmit("Server deleted")
        }
    }

    fun testServer(server: McpServerConfig) {
        viewModelScope.launch {
            _testStatuses.update { it + (server.id to ServerTestStatus.Testing) }
            try {
                val tools = mcpClient.listTools(server, forceReinitialize = true)
                _testStatuses.update { it + (server.id to ServerTestStatus.Success(tools.size)) }
                updateToolsForServer(server.name, tools)
            } catch (e: Exception) {
                val message = e.message?.takeIf { it.isNotBlank() } ?: "Connection failed"
                _testStatuses.update { it + (server.id to ServerTestStatus.Error(message)) }
                _snackbarMessages.tryEmit("${server.name}: $message")
            }
        }
    }

    fun getCachedToolsJson(): String = McpClient.toolsToJson(_cachedTools.value)

    fun getSystemPromptText(): String = McpClient.buildSystemPromptText(_cachedTools.value)

    fun refreshAllToolsAsync(notifyJs: Boolean = true) {
        viewModelScope.launch {
            refreshAllTools(servers.value, notifyJs = notifyJs)
        }
    }

    fun requestToolCall(
        requestId: String,
        serverName: String,
        toolName: String,
        argsJson: String,
    ) {
        val server = servers.value.firstOrNull { it.name == serverName }
            ?: servers.value.firstOrNull { it.name.equals(serverName, ignoreCase = true) }

        if (server == null) {
            val errorMsg = "MCP server not found: $serverName"
            emitJsError(requestId, errorMsg)
            _snackbarMessages.tryEmit(errorMsg)
            return
        }

        if (server.permission == ToolsPermission.ON_DEMAND) {
            _pendingApprovals.update { queue ->
                queue + PendingToolApproval(
                    requestId = requestId,
                    serverName = server.name,
                    toolName = toolName,
                    argsJson = argsJson,
                )
            }
        } else {
            executeToolCall(server, requestId, toolName, argsJson)
        }
    }

    fun approveToolCall(approval: PendingToolApproval) {
        _pendingApprovals.update { queue -> queue.filterNot { it.requestId == approval.requestId } }
        val server = servers.value.firstOrNull { it.name == approval.serverName }
        if (server == null) {
            emitJsError(approval.requestId, "MCP server no longer exists: ${approval.serverName}")
            return
        }
        executeToolCall(server, approval.requestId, approval.toolName, approval.argsJson)
    }

    fun denyToolCall(approval: PendingToolApproval) {
        _pendingApprovals.update { queue -> queue.filterNot { it.requestId == approval.requestId } }
        emitJsError(approval.requestId, "User denied tool call '${approval.toolName}'")
    }

    fun showMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    private fun executeToolCall(
        server: McpServerConfig,
        requestId: String,
        toolName: String,
        argsJson: String,
    ) {
        viewModelScope.launch {
            try {
                val resultJson = mcpClient.callTool(server, toolName, argsJson)
                _jsCallbacks.emit(
                    JsCallbackEvent(
                        requestId = requestId,
                        resultJson = resultJson,
                        isError = false,
                    )
                )
            } catch (e: Exception) {
                val errorMsg = e.message?.takeIf { it.isNotBlank() } ?: "Tool call failed"
                emitJsError(requestId, errorMsg)
                _snackbarMessages.tryEmit("${server.name} / $toolName: $errorMsg")
            }
        }
    }

    private suspend fun refreshAllTools(currentServers: List<McpServerConfig>, notifyJs: Boolean) {
        if (currentServers.isEmpty()) {
            _cachedTools.value = emptyList()
            if (notifyJs) {
                _jsCallbacks.emit(JsCallbackEvent("listTools", "[]", false))
            }
            return
        }
        val combined = currentServers.map { server ->
            viewModelScope.async {
                try {
                    mcpClient.listTools(server)
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }.awaitAll().flatten()

        _cachedTools.value = combined
        if (notifyJs) {
            _jsCallbacks.emit(
                JsCallbackEvent(
                    requestId = "listTools",
                    resultJson = McpClient.toolsToJson(combined),
                    isError = false,
                )
            )
        }
    }

    private fun updateToolsForServer(serverName: String, newTools: List<McpTool>) {
        _cachedTools.update { existing ->
            existing.filterNot { it.serverName == serverName } + newTools
        }
    }

    private fun emitJsError(requestId: String, message: String) {
        val errorJson = JSONObject().put("error", message).toString()
        _jsCallbacks.tryEmit(
            JsCallbackEvent(
                requestId = requestId,
                resultJson = errorJson,
                isError = true,
            )
        )
    }
}
