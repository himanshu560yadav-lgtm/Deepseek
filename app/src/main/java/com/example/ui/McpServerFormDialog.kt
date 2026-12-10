package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.McpServerConfig
import com.example.data.ToolsPermission
import java.util.UUID

@Composable
fun McpServerFormDialog(
    initialServer: McpServerConfig?,
    existingNames: Set<String>,
    onDismiss: () -> Unit,
    onSave: (McpServerConfig) -> Unit,
) {
    var name by remember(initialServer) { mutableStateOf(initialServer?.name.orEmpty()) }
    var url by remember(initialServer) { mutableStateOf(initialServer?.url.orEmpty()) }
    var bearerToken by remember(initialServer) { mutableStateOf(initialServer?.bearerToken.orEmpty()) }
    var showToken by remember { mutableStateOf(false) }
    var permission by remember(initialServer) {
        mutableStateOf(initialServer?.permission ?: ToolsPermission.ALWAYS_ALLOW_ALL)
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val errNameRequired = stringResource(R.string.err_name_required)
    val errHttpsRequired = stringResource(R.string.err_https_required)
    val errDuplicateName = stringResource(R.string.err_duplicate_name)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialServer == null) {
                    stringResource(R.string.dialog_add_server_title)
                } else {
                    stringResource(R.string.dialog_edit_server_title)
                },
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_name_input"),
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.field_url)) },
                    placeholder = { Text("https://example.com/mcp") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_url_input"),
                )

                OutlinedTextField(
                    value = bearerToken,
                    onValueChange = { bearerToken = it },
                    label = { Text(stringResource(R.string.field_bearer_token)) },
                    singleLine = true,
                    visualTransformation = if (showToken) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showToken = !showToken },
                            modifier = Modifier.testTag("toggle_token_visibility_button"),
                        ) {
                            Icon(
                                imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(R.string.cd_toggle_token_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_token_input"),
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.field_tools_permission),
                    style = MaterialTheme.typography.titleSmall,
                )

                PermissionRadioRow(
                    label = stringResource(R.string.permission_always_allow),
                    selected = permission == ToolsPermission.ALWAYS_ALLOW_ALL,
                    onClick = { permission = ToolsPermission.ALWAYS_ALLOW_ALL },
                    testTag = "permission_always_allow_option",
                )

                PermissionRadioRow(
                    label = stringResource(R.string.permission_on_demand),
                    selected = permission == ToolsPermission.ON_DEMAND,
                    onClick = { permission = ToolsPermission.ON_DEMAND },
                    testTag = "permission_on_demand_option",
                )

                validationError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedUrl = url.trim()
                    val otherNames = if (initialServer != null) {
                        existingNames - initialServer.name.lowercase()
                    } else {
                        existingNames
                    }

                    when {
                        trimmedName.isEmpty() -> validationError = errNameRequired
                        trimmedName.lowercase() in otherNames -> validationError = errDuplicateName
                        !trimmedUrl.startsWith("https://", ignoreCase = true) -> validationError = errHttpsRequired
                        else -> {
                            onSave(
                                McpServerConfig(
                                    id = initialServer?.id ?: UUID.randomUUID().toString(),
                                    name = trimmedName,
                                    url = trimmedUrl,
                                    bearerToken = bearerToken.trim(),
                                    permission = permission,
                                )
                            )
                        }
                    }
                },
                modifier = Modifier.testTag("save_server_dialog_button"),
            ) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_server_dialog_button"),
            ) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}

@Composable
private fun PermissionRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
