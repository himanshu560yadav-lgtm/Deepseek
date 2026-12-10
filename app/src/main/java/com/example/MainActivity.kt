package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainViewModel
import com.example.ui.SettingsScreen
import com.example.ui.ToolApprovalDialog
import com.example.ui.WebViewScreen
import com.example.ui.theme.DeepSeekMcpTheme
import com.example.webview.AndroidMcpBridge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeepSeekMcpTheme {
                DeepSeekMcpApp()
            }
        }
    }
}

@Composable
private fun DeepSeekMcpApp(viewModel: MainViewModel = viewModel()) {
    val savedPatchCode by viewModel.savedPatchCode.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val testStatuses by viewModel.testStatuses.collectAsStateWithLifecycle()
    val pendingApprovals by viewModel.pendingApprovals.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val mcpBridge = remember(viewModel) {
        AndroidMcpBridge(
            getCachedToolsJson = { viewModel.getCachedToolsJson() },
            getSystemPrompt = { viewModel.getSystemPromptText() },
            onRefreshToolsRequested = { viewModel.refreshAllToolsAsync(notifyJs = true) },
            onCallToolRequested = { requestId, serverName, toolName, argsJson ->
                viewModel.requestToolCall(requestId, serverName, toolName, argsJson)
            },
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WebViewScreen(
            savedPatchCode = savedPatchCode,
            reloadTrigger = reloadTrigger,
            isSettingsVisible = showSettings,
            jsCallbacks = viewModel.jsCallbacks,
            mcpBridge = mcpBridge,
            onOpenSettings = { showSettings = true },
            onNotifyMessage = viewModel::showMessage,
        )

        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                SettingsScreen(
                    savedPatchCode = savedPatchCode,
                    servers = servers,
                    testStatuses = testStatuses,
                    onBack = { showSettings = false },
                    onSavePatch = viewModel::savePatch,
                    onDeletePatch = viewModel::deletePatch,
                    onUpsertServer = viewModel::upsertServer,
                    onDeleteServer = viewModel::deleteServer,
                    onTestServer = viewModel::testServer,
                    onReloadPage = {
                        reloadTrigger++
                        showSettings = false
                    },
                    onNotifyMessage = viewModel::showMessage,
                )
            }
        }

        pendingApprovals.firstOrNull()?.let { approval ->
            ToolApprovalDialog(
                approval = approval,
                onAllow = { viewModel.approveToolCall(approval) },
                onDeny = { viewModel.denyToolCall(approval) },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp),
        )
    }
}
