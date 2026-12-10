# DeepSeek MCP

## What the app is

This is a small Android app that opens the DeepSeek chat website (`chat.deepseek.com`) inside a WebView and connects it to an MCP server of the user's choice. The DeepSeek website has no MCP support of its own, so the app adds it from outside. The chat stays the normal DeepSeek chat; the app only adds a bridge between the chat and the MCP server.

## How it works

1. The app opens `chat.deepseek.com` in a WebView. The user logs in there normally.
2. A patch, which is a small JavaScript file saved in the app settings, is injected into the page every time the page loads (and on in-page navigation).
3. The patch reads each new reply from the model. If the reply contains a tool request, the patch sends it to the app through a bridge named `AndroidMCP`.
4. The bridge has three parts: `listTools` to fetch the tool list, `callTool` to run a tool, and `window.onMcpResult` to hand the result back to the page (plus `getSystemPromptText` to provide the tool instructions).
5. The native side of the app calls the user's remote MCP server over HTTPS, using the saved URL and the optional bearer token.
6. The result comes back to the patch, which types it into the chat box and sends it, so the model continues its answer using that result.
7. The model is told how to ask for a tool by a system prompt: it writes JSON inside an `<mcp_call>` tag, with the server name, tool name, and its arguments.

## What the app contains

- A WebView showing `chat.deepseek.com`.
- A settings icon at the top right.
- An **Inject Patch** section: paste or load a JavaScript file, a **Save** button that keeps it permanently, and a **Delete Patch** button to remove it and add a new one.
- An **MCP Servers** section: **Add Custom MCP Server** with a name, a URL, and an optional bearer token. A tools permission option with two choices, **Always Allow All** and **On Demand**, kept on **Always Allow All** by default.
- A **Reload** button that reloads the page after the patch is changed.

## What the user must provide

- A DeepSeek account, logged in inside the WebView.
- An MCP server reachable over HTTPS that supports Streamable HTTP, for example the Android Remote Control MCP server by `danielealbano`.
- The patch JavaScript and the system prompt text. These are written separately and pasted into the settings, and they can be replaced at any time without rebuilding the app. A minimal starter patch is included in `sample_patch.js`.

## What the app does not do

- It does not use any DeepSeek API or API key.
- It does not include sign-in or OAuth for the MCP server; only a bearer token is supported.
- It does not run an MCP server by itself, and it does not need Termux or any local proxy.
- It does not change the DeepSeek website or collect any data; everything stays between the phone, DeepSeek, and the user's own MCP server.

## When something breaks

If DeepSeek changes the layout of its website, the patch may stop finding the chat box or the send button. The app itself does not need to change: only the patch is replaced from the settings, then the **Reload Page** button is pressed.

## How to download the APK from GitHub Actions

No local setup is required. Every push to the `main` branch automatically builds an installable debug APK, and you can also run a build manually.

1. Open your repository on GitHub and click the **Actions** tab at the top.
2. In the left sidebar, click **Build Debug APK**.
   - To start a build manually, click **Run workflow** -> **Run workflow**.
3. Click the latest completed workflow run (green checkmark).
4. Scroll down to the **Artifacts** section and click **app-debug** to download the ZIP file.
5. Unzip the downloaded file to get `app-debug.apk`, transfer it to your Android phone (Android 8.0 / API 26 or higher), and tap it to install (allow installing from unknown sources if prompted).
