package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PendingToolApproval
import org.json.JSONObject

@Composable
fun ToolApprovalDialog(
    approval: PendingToolApproval,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    val formattedArgs = remember(approval.argsJson) {
        try {
            if (approval.argsJson.isBlank()) "{}" else JSONObject(approval.argsJson).toString(2)
        } catch (_: Exception) {
            approval.argsJson
        }
    }

    AlertDialog(
        onDismissRequest = onDeny,
        title = {
            Text(text = stringResource(R.string.dialog_tool_approval_title))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${stringResource(R.string.dialog_tool_approval_server)}: ${approval.serverName}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "${stringResource(R.string.dialog_tool_approval_tool)}: ${approval.toolName}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.dialog_tool_approval_args),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                ) {
                    Text(
                        text = formattedArgs,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("tool_approval_allow_button"),
            ) {
                Text(stringResource(R.string.btn_allow))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDeny,
                modifier = Modifier.testTag("tool_approval_deny_button"),
            ) {
                Text(stringResource(R.string.btn_deny))
            }
        },
    )
}
