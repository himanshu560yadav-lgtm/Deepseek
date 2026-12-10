package com.example.webview

import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject

class AndroidMcpBridge(
    private val getCachedToolsJson: () -> String,
    private val getSystemPrompt: () -> String,
    private val onRefreshToolsRequested: () -> Unit,
    private val onCallToolRequested: (requestId: String, serverName: String, toolName: String, argsJson: String) -> Unit,
) {
    @JavascriptInterface
    fun listTools(): String {
        onRefreshToolsRequested()
        return getCachedToolsJson()
    }

    @JavascriptInterface
    fun callTool(requestId: String, serverName: String, toolName: String, argsJson: String) {
        onCallToolRequested(requestId, serverName, toolName, argsJson)
    }

    @JavascriptInterface
    fun getSystemPromptText(): String {
        onRefreshToolsRequested()
        return getSystemPrompt()
    }

    companion object {
        const val INTERFACE_NAME = "AndroidMCP"

        fun deliverResultToWebView(
            webView: WebView,
            requestId: String,
            resultJson: String,
            isError: Boolean,
        ) {
            val script = """
                (function() {
                  if (typeof window.onMcpResult === 'function') {
                    window.onMcpResult(${jsQuote(requestId)}, ${jsQuote(resultJson)}, $isError);
                  }
                })();
            """.trimIndent()
            webView.post {
                webView.evaluateJavascript(script, null)
            }
        }

        private fun jsQuote(value: String): String =
            JSONObject.quote(value)
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
    }
}
