package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberLight
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.JadeContainer
import com.example.ui.theme.JadeSecondary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import org.json.JSONObject

private class ChatGptJsBridge(
    private val mainHandler: Handler,
    private val onStatusUpdate: (stage: String, message: String) -> Unit,
    private val onResultReceived: (text: String) -> Unit
) {
    @JavascriptInterface
    fun onStatus(stage: String, message: String) {
        mainHandler.post { onStatusUpdate(stage, message) }
    }

    @JavascriptInterface
    fun onTranslationReady(text: String) {
        mainHandler.post { onResultReceived(text) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChatGptWebAutomationDialog(
    prompt: String,
    onTranslationReceived: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val currentOnReceived by rememberUpdatedState(onTranslationReceived)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var pageProgress by remember { mutableIntStateOf(0) }
    var stage by remember { mutableStateOf("LOADING") }
    var statusText by remember { mutableStateOf("Đang mở ChatGPT Web (không cần đăng nhập)...") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var hasAppliedResult by remember { mutableStateOf(false) }

    val jsBridge = remember {
        ChatGptJsBridge(
            mainHandler = mainHandler,
            onStatusUpdate = { newStage, msg ->
                stage = newStage
                statusText = msg
            },
            onResultReceived = { rawText ->
                if (!hasAppliedResult && rawText.isNotBlank()) {
                    val ok = currentOnReceived(rawText)
                    if (ok) {
                        hasAppliedResult = true
                        stage = "DONE"
                        statusText = "Đã tự động nhận và ghép phụ đề Tiếng Việt!"
                        mainHandler.postDelayed({ currentOnDismiss() }, 450L)
                    } else {
                        statusText = "Đã nhận phản hồi nhưng chưa khớp định dạng, bạn có thể nhấn 'Nhận kết quả' khi hoàn tất."
                    }
                }
            }
        )
    }

    val automationScript = remember(prompt) {
        buildAutomationScript(prompt)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("HanSubBridge")
                destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ObsidianBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Control Header
                Surface(
                    color = StudioSurface,
                    tonalElevation = 4.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("close_chatgpt_webview_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Đóng WebView",
                                        tint = TextPrimary
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ChatGPT Web Tự Động",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (stage == "DONE") JadeSecondary else AmberLight,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (stage == "WAITING_RESPONSE" || stage == "SENT" || stage == "STREAMING") {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = JadeSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { webViewRef?.reload() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("reload_chatgpt_webview_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Tải lại trang",
                                        tint = TextSecondary
                                    )
                                }
                            }
                        }

                        if (pageProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { pageProgress / 100f },
                                color = AmberPrimary,
                                trackColor = StudioSurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                            )
                        }
                    }
                }

                // Embedded ChatGPT WebView
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("chatgpt_webview"),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                val webView = this
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )

                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(webView, true)
                                }

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    mediaPlaybackRequiresUserGesture = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    userAgentString = userAgentString.replace("; wv", "")
                                }

                                addJavascriptInterface(jsBridge, "HanSubBridge")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        return false
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        stage = "LOADING"
                                        statusText = "Đang tải chatgpt.com..."
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        if (!hasAppliedResult) {
                                            view?.evaluateJavascript(automationScript, null)
                                        }
                                    }
                                }

                                loadUrl("https://chatgpt.com/")
                                webViewRef = this
                            }
                        }
                    )
                }

                // Manual Fallback / Force-Trigger Control Bar
                Surface(
                    color = StudioSurfaceElevated,
                    tonalElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                hasAppliedResult = false
                                statusText = "Đang thử điền & gửi lại Master Prompt..."
                                webViewRef?.evaluateJavascript(buildManualResendScript(prompt), null)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("webview_force_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = AmberLight
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gửi lại Prompt", color = TextPrimary)
                        }

                        Button(
                            onClick = {
                                webViewRef?.evaluateJavascript(buildManualExtractScript(), null)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JadeSecondary,
                                contentColor = ObsidianBg
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("webview_force_extract_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DownloadDone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Nhận kết quả ngay",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildAutomationScript(prompt: String): String {
    val quotedPrompt = JSONObject.quote(prompt)
    return """
        (function() {
            if (window.__hansubRunning) return;
            window.__hansubRunning = true;
            window.__hansubPrompt = $quotedPrompt;
            window.__hansubSent = false;
            window.__hansubInitialAssistantCount = 0;
            window.__hansubLastText = "";
            window.__hansubStableTicks = 0;
            window.__hansubDelivered = false;

            function dismissGuestModals() {
                var buttons = Array.from(document.querySelectorAll('button, a'));
                for (var i = 0; i < buttons.length; i++) {
                    var txt = (buttons[i].innerText || '').trim().toLowerCase();
                    if (txt.includes('stay logged out') ||
                        txt.includes('continue without') ||
                        txt.includes('tiếp tục không cần') ||
                        txt.includes('duy trì đăng xuất') ||
                        txt.includes('maybe later') ||
                        txt.includes('accept all') ||
                        txt.includes('reject all')) {
                        try { buttons[i].click(); } catch (e) {}
                    }
                }
            }

            function findInputEl() {
                return document.querySelector('#prompt-textarea') ||
                       document.querySelector('div.ProseMirror[contenteditable="true"]') ||
                       document.querySelector('div[contenteditable="true"][data-id]') ||
                       document.querySelector('textarea[placeholder]');
            }

            function setInputText(el, text) {
                el.focus();
                if (el.tagName === 'TEXTAREA') {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value').set;
                    setter.call(el, text);
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                } else {
                    try {
                        document.execCommand('selectAll', false, null);
                        var inserted = document.execCommand('insertText', false, text);
                        if (!inserted) {
                            el.innerText = text;
                            el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: text }));
                        }
                    } catch (e) {
                        el.innerText = text;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                    }
                }
            }

            function findSendButton() {
                return document.querySelector('button[data-testid="send-button"]') ||
                       document.querySelector('button[aria-label*="Send prompt"]') ||
                       document.querySelector('button[aria-label*="Send"]') ||
                       document.querySelector('button[aria-label*="Gửi"]') ||
                       document.querySelector('form button[type="submit"]');
            }

            function isPromptOrChrome(el, t) {
                if (!el || !t) return true;
                if (el.querySelector('#prompt-textarea, textarea, form')) return true;
                if (t.includes('PHỤ ĐỀ GỐC CẦN DỊCH') || t.includes('QUY TẮC BẮT BUỘC')) return true;
                return false;
            }

            function getAssistantElements() {
                var selectors = [
                    '[data-message-author-role="assistant"] .markdown',
                    '[data-message-author-role="assistant"]',
                    '[data-turn="assistant"] .markdown',
                    '[data-turn="assistant"]',
                    'article[data-testid*="conversation-turn"] .markdown',
                    'article[data-testid*="conversation-turn"]',
                    'main .markdown',
                    '[class*="markdown"]',
                    '[class*="prose"]'
                ];
                for (var s = 0; s < selectors.length; s++) {
                    var found = document.querySelectorAll(selectors[s]);
                    var filtered = [];
                    for (var i = 0; i < found.length; i++) {
                        var t = (found[i].innerText || found[i].textContent || '').trim();
                        if (!isPromptOrChrome(found[i], t)) {
                            filtered.push(found[i]);
                        }
                    }
                    if (filtered.length > 0) return filtered;
                }
                return [];
            }

            function findFallbackTranslationText() {
                var candidates = document.querySelectorAll('article, section, [class*="markdown"], [class*="prose"], div');
                var bestText = '';
                var bestScore = 0;
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var t = (el.innerText || '').trim();
                    if (t.length < 6) continue;
                    if (isPromptOrChrome(el, t)) continue;
                    var matches = t.match(/\[\d+\]/g);
                    var count = matches ? matches.length : 0;
                    if (count > bestScore || (count === bestScore && count > 0 && t.length < bestText.length)) {
                        bestScore = count;
                        bestText = t;
                    }
                }
                if (bestScore > 0) return bestText;

                var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                var marker = 'PHỤ ĐỀ GỐC CẦN DỊCH:';
                var markerPos = bodyText.lastIndexOf(marker);
                if (markerPos >= 0) {
                    var afterPrompt = bodyText.substring(markerPos + marker.length);
                    var lines = afterPrompt.split('\n');
                    var replyLines = [];
                    var seenNonChinese = false;
                    for (var k = 0; k < lines.length; k++) {
                        var ln = lines[k].trim();
                        if (!ln) continue;
                        if (ln.includes('Hỏi ChatGPT') || ln.includes('Ask anything') || ln === 'Đăng nhập') continue;
                        if (/\[\d+\]/.test(ln) && !/[\u4E00-\u9FFF]/.test(ln)) {
                            seenNonChinese = true;
                        }
                        if (seenNonChinese) {
                            replyLines.push(ln);
                        }
                    }
                    if (replyLines.length > 0) {
                        return replyLines.join('\n');
                    }
                }
                return '';
            }

            function isGenerating() {
                return !!(document.querySelector('button[data-testid="stop-button"]') ||
                          document.querySelector('button[aria-label*="Stop streaming"]') ||
                          document.querySelector('button[aria-label*="Stop generating"]') ||
                          document.querySelector('button[aria-label*="Dừng"]'));
            }

            window.__hansubTriggerSend = function() {
                dismissGuestModals();
                var input = findInputEl();
                if (!input) {
                    HanSubBridge.onStatus('WAITING_PAGE', 'Chờ trang sẵn sàng (nếu có xác minh bảo mật, hãy chạm 1 lần)...');
                    return false;
                }
                var assistantEls = getAssistantElements();
                window.__hansubInitialAssistantCount = assistantEls.length;
                setInputText(input, window.__hansubPrompt);
                HanSubBridge.onStatus('INJECTING', 'Đã nhập Master Prompt, đang bấm Gửi...');
                setTimeout(function() {
                    var btn = findSendButton();
                    if (btn && !btn.disabled && btn.getAttribute('aria-disabled') !== 'true') {
                        btn.click();
                        window.__hansubSent = true;
                        HanSubBridge.onStatus('SENT', 'Đã gửi Prompt! Đang chờ ChatGPT dịch...');
                    } else {
                        input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                        window.__hansubSent = true;
                        HanSubBridge.onStatus('SENT', 'Đã gửi Prompt! Đang chờ ChatGPT dịch...');
                    }
                }, 400);
                return true;
            };

            window.__hansubExtractNow = function(force) {
                var text = '';
                var assistantEls = getAssistantElements();
                if (assistantEls.length > 0 && (force || assistantEls.length > window.__hansubInitialAssistantCount)) {
                    for (var i = assistantEls.length - 1; i >= 0; i--) {
                        var candidate = (assistantEls[i].innerText || assistantEls[i].textContent || '').trim();
                        if (/\[\d+\]/.test(candidate)) {
                            text = candidate;
                            break;
                        }
                    }
                    if (!text && force) {
                        var lastEl = assistantEls[assistantEls.length - 1];
                        text = (lastEl.innerText || lastEl.textContent || '').trim();
                    }
                }
                if (!text || !/\[\d+\]/.test(text)) {
                    var fallbackText = findFallbackTranslationText();
                    if (fallbackText) {
                        text = fallbackText;
                    }
                }
                if (!text) return false;
                if (force) {
                    window.__hansubDelivered = true;
                    HanSubBridge.onTranslationReady(text);
                    return true;
                }
                return text;
            };

            var timer = setInterval(function() {
                if (window.__hansubDelivered) {
                    clearInterval(timer);
                    return;
                }

                if (!window.__hansubSent) {
                    window.__hansubTriggerSend();
                    return;
                }

                var generating = isGenerating();
                var text = window.__hansubExtractNow(false);

                if (generating) {
                    window.__hansubStableTicks = 0;
                    if (text) {
                        window.__hansubLastText = text;
                        HanSubBridge.onStatus('STREAMING', 'ChatGPT đang dịch (' + text.length + ' ký tự)...');
                    } else {
                        HanSubBridge.onStatus('WAITING_RESPONSE', 'ChatGPT đang suy nghĩ...');
                    }
                    return;
                }

                if (text && text.length > 0) {
                    if (text === window.__hansubLastText) {
                        window.__hansubStableTicks++;
                    } else {
                        window.__hansubLastText = text;
                        window.__hansubStableTicks = 0;
                    }

                    if (window.__hansubStableTicks >= 2) {
                        window.__hansubDelivered = true;
                        clearInterval(timer);
                        HanSubBridge.onTranslationReady(text);
                    }
                }
            }, 600);
        })();
    """.trimIndent()
}

private fun buildManualResendScript(prompt: String): String {
    val quotedPrompt = JSONObject.quote(prompt)
    return """
        (function() {
            window.__hansubPrompt = $quotedPrompt;
            window.__hansubSent = false;
            window.__hansubDelivered = false;
            window.__hansubLastText = "";
            window.__hansubStableTicks = 0;
            if (typeof window.__hansubTriggerSend === 'function') {
                window.__hansubTriggerSend();
            }
        })();
    """.trimIndent()
}

private fun buildManualExtractScript(): String {
    return """
        (function() {
            if (typeof window.__hansubExtractNow === 'function') {
                var ok = window.__hansubExtractNow(true);
                if (!ok) {
                    HanSubBridge.onStatus('WAITING_RESPONSE', 'Chưa thấy nội dung trả lời từ ChatGPT trên trang.');
                }
            }
        })();
    """.trimIndent()
}
