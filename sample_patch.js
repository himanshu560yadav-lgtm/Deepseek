(() => {
  if (window.__deepseekMcpPatchActive || !window.AndroidMCP) return;
  window.__deepseekMcpPatchActive = true;

  // CSS selectors — update these if DeepSeek changes its web DOM:
  const INPUT_SELECTOR = 'textarea#chat-input, textarea[placeholder]'; // Chat input box
  const SEND_BTN_SELECTOR = 'div[role="button"][aria-disabled="false"], button[type="submit"]'; // Send button
  const REPLY_SELECTOR = '.ds-markdown, [class*="markdown"]'; // Assistant reply message container

  const handledCalls = new Set();
  const pendingIds = new Set();

  function sendChatMessage(text) {
    const input = document.querySelector(INPUT_SELECTOR);
    if (!input) return;
    const setter = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')?.set;
    if (setter) setter.call(input, text); else input.value = text;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    setTimeout(() => {
      const btn = document.querySelector(SEND_BTN_SELECTOR);
      if (btn) btn.click();
      else input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    }, 150);
  }

  window.onMcpResult = (requestId, resultJson, isError) => {
    if (!pendingIds.delete(requestId)) return;
    const label = isError ? 'MCP Tool Error' : 'MCP Tool Result';
    sendChatMessage(`[${label} (${requestId})]\n${resultJson}`);
  };

  function scanLatestReply() {
    const replies = document.querySelectorAll(REPLY_SELECTOR);
    const last = replies[replies.length - 1];
    if (!last) return;
    const match = last.textContent?.match(/<mcp_call>([\s\S]*?)<\/mcp_call>/);
    if (!match) return;
    const raw = match[1].trim();
    if (handledCalls.has(raw)) return;
    try {
      const call = JSON.parse(raw);
      if (!call.server || !call.tool) return;
      handledCalls.add(raw);
      const reqId = `mcp_${Date.now()}`;
      pendingIds.add(reqId);
      window.AndroidMCP.callTool(reqId, call.server, call.tool, JSON.stringify(call.args || {}));
    } catch (_) { /* Wait until JSON block finishes streaming */ }
  }

  const waitTimer = setInterval(() => {
    if (!document.querySelector(INPUT_SELECTOR)) return;
    clearInterval(waitTimer);
    new MutationObserver(scanLatestReply).observe(document.body, { childList: true, subtree: true, characterData: true });
    scanLatestReply();
  }, 500);
})();
