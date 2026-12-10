package com.example.data

import java.util.UUID

enum class ToolsPermission {
    ALWAYS_ALLOW_ALL,
    ON_DEMAND,
}

data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val bearerToken: String = "",
    val permission: ToolsPermission = ToolsPermission.ALWAYS_ALLOW_ALL,
)

data class McpTool(
    val serverName: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String,
)

data class PendingToolApproval(
    val requestId: String,
    val serverName: String,
    val toolName: String,
    val argsJson: String,
)

sealed interface ServerTestStatus {
    data object Testing : ServerTestStatus
    data class Success(val toolCount: Int) : ServerTestStatus
    data class Error(val message: String) : ServerTestStatus
}
