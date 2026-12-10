package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.McpServerConfig
import com.example.data.ServerTestStatus
import com.example.data.ToolsPermission

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    savedPatchCode: String,
    servers: List<McpServerConfig>,
    testStatuses: Map<String, ServerTestStatus>,
    onBack: () -> Unit,
    onSavePatch: (String) -> Unit,
    onDeletePatch: () -> Unit,
    onUpsertServer: (McpServerConfig) -> Unit,
    onDeleteServer: (String) -> Unit,
    onTestServer: (McpServerConfig) -> Unit,
    onReloadPage: () -> Unit,
    onNotifyMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var patchDraft by remember { mutableStateOf(savedPatchCode) }
    LaunchedEffect(savedPatchCode) {
        patchDraft = savedPatchCode
    }

    var showServerDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<McpServerConfig?>(null) }

    val msgFileLoaded = stringResource(R.string.msg_file_loaded)
    val errFileRead = stringResource(R.string.err_file_read)

    val jsFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }
            if (content != null) {
                patchDraft = content
                onNotifyMessage(msgFileLoaded)
            } else {
                onNotifyMessage(errFileRead)
            }
        } catch (e: Exception) {
            onNotifyMessage("$errFileRead: ${e.message ?: "unknown error"}")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Section 1: Inject Patch
                InjectPatchSection(
                    patchText = patchDraft,
                    onPatchTextChange = { patchDraft = it },
                    onPickJsFile = {
                        jsFilePicker.launch(arrayOf("*/*"))
                    },
                    onSavePatch = { onSavePatch(patchDraft) },
                    onDeletePatch = {
                        patchDraft = ""
                        onDeletePatch()
                    },
                )

                // Section 2: MCP Servers
                McpServersSection(
                    servers = servers,
                    testStatuses = testStatuses,
                    onAddServerClick = {
                        editingServer = null
                        showServerDialog = true
                    },
                    onEditServer = { server ->
                        editingServer = server
                        showServerDialog = true
                    },
                    onDeleteServer = onDeleteServer,
                    onTestServer = onTestServer,
                )

                // Section 3: Reload
                ReloadSection(onReloadPage = onReloadPage)

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showServerDialog) {
        McpServerFormDialog(
            initialServer = editingServer,
            existingNames = servers.map { it.name.lowercase() }.toSet(),
            onDismiss = { showServerDialog = false },
            onSave = { config ->
                onUpsertServer(config)
                showServerDialog = false
            },
        )
    }
}

@Composable
private fun InjectPatchSection(
    patchText: String,
    onPatchTextChange: (String) -> Unit,
    onPickJsFile: () -> Unit,
    onSavePatch: () -> Unit,
    onDeletePatch: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.section_inject_patch),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            OutlinedTextField(
                value = patchText,
                onValueChange = onPatchTextChange,
                placeholder = { Text(stringResource(R.string.patch_placeholder)) },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                minLines = 8,
                maxLines = 14,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("patch_code_input"),
            )

            FilledTonalButton(
                onClick = onPickJsFile,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_js_file_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_pick_js_file))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onSavePatch,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_patch_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_save))
                }

                OutlinedButton(
                    onClick = onDeletePatch,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("delete_patch_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_delete_patch))
                }
            }
        }
    }
}

@Composable
private fun McpServersSection(
    servers: List<McpServerConfig>,
    testStatuses: Map<String, ServerTestStatus>,
    onAddServerClick: () -> Unit,
    onEditServer: (McpServerConfig) -> Unit,
    onDeleteServer: (String) -> Unit,
    onTestServer: (McpServerConfig) -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.section_mcp_servers),
                style = MaterialTheme.typography.titleMedium,
            )

            Button(
                onClick = onAddServerClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_mcp_server_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_add_mcp_server))
            }

            if (servers.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_servers_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    servers.forEach { server ->
                        McpServerCard(
                            server = server,
                            testStatus = testStatuses[server.id],
                            onEdit = { onEditServer(server) },
                            onDelete = { onDeleteServer(server.id) },
                            onTest = { onTestServer(server) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun McpServerCard(
    server: McpServerConfig,
    testStatus: ServerTestStatus?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTest: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mcp_server_card_${server.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = server.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = server.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AssistChip(
                    onClick = onEdit,
                    label = {
                        Text(
                            text = if (server.permission == ToolsPermission.ALWAYS_ALLOW_ALL) {
                                stringResource(R.string.permission_always_allow)
                            } else {
                                stringResource(R.string.permission_on_demand)
                            },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }

            if (testStatus != null) {
                when (testStatus) {
                    is ServerTestStatus.Testing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Testing connection…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is ServerTestStatus.Success -> {
                        val toolWord = if (testStatus.toolCount == 1) "tool" else "tools"
                        Text(
                            text = "Connected: ${testStatus.toolCount} $toolWord found",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    is ServerTestStatus.Error -> {
                        Text(
                            text = "Error: ${testStatus.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onTest,
                    enabled = testStatus !is ServerTestStatus.Testing,
                    modifier = Modifier.testTag("test_server_button_${server.id}"),
                ) {
                    Text(stringResource(R.string.btn_test))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_server_button_${server.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.cd_edit_server),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_server_button_${server.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.cd_delete_server),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReloadSection(onReloadPage: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.section_reload),
                style = MaterialTheme.typography.titleMedium,
            )
            Button(
                onClick = onReloadPage,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reload_page_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.btn_reload_page))
            }
        }
    }
}
