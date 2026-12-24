package com.example.ailoopbridge

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var root: LinearLayout
    private lateinit var uiWebView: WebView
    private lateinit var architectWebView: WebView
    private lateinit var qwenWebView: WebView
    private lateinit var navBar: LinearLayout

    private var architectLoaded = false
    private var qwenLoaded = false

    private var lastAnswerText: String = ""
    private var stableCount: Int = 0
    private var previousQwenAnswer: String = ""
    private var lastArchitectPrompt: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(root)

        uiWebView = WebView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        setupWebView(uiWebView)
        uiWebView.addJavascriptInterface(Bridge(), "AndroidBridge")
        uiWebView.loadUrl("file:///android_asset/www/index.html")

        architectWebView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            visibility = View.GONE
        }
        setupWebView(architectWebView)
        architectWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                architectLoaded = true
                log("Architect loaded: $url")
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                log("Architect error: ${error?.description}")
            }
        }
        architectWebView.loadUrl("https://www.google.com/search?udm=50")

        qwenWebView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            visibility = View.GONE
        }
        setupWebView(qwenWebView)
        qwenWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                qwenLoaded = true
                log("Qwen loaded: $url")
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                log("Qwen error: ${error?.description}")
            }
        }
        qwenWebView.loadUrl("https://chat.qwen.ai")

        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val btnUi = Button(this).apply { text = "UI"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val btnArch = Button(this).apply { text = "GOOGLE AI"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val btnQwen = Button(this).apply { text = "QWEN"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }

        btnUi.setOnClickListener { showWebView("ui") }
        btnArch.setOnClickListener { showWebView("arch") }
        btnQwen.setOnClickListener { showWebView("qwen") }

        navBar.addView(btnUi)
        navBar.addView(btnArch)
        navBar.addView(btnQwen)

        root.addView(uiWebView)
        root.addView(architectWebView)
        root.addView(qwenWebView)
        root.addView(navBar)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(uiWebView, true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(architectWebView, true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(qwenWebView, true)
    }

    private fun showWebView(which: String) {
        uiWebView.visibility = if (which == "ui") View.VISIBLE else View.GONE
        architectWebView.visibility = if (which == "arch") View.VISIBLE else View.GONE
        qwenWebView.visibility = if (which == "qwen") View.VISIBLE else View.GONE
        if (which != "ui") CookieManager.getInstance().flush()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(wv: WebView) {
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.databaseEnabled = true
        wv.settings.allowFileAccess = true
        wv.settings.allowContentAccess = true
        wv.settings.userAgentString = wv.settings.userAgentString.replace("; wv", "")
    }

    private fun log(msg: String) {
        Log.d("AiLoopBridge", msg)
        runOnUiThread {
            uiWebView.evaluateJavascript(
                "console.log(${JSONObject.quote("Bridge: $msg")});",
                null
            )
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun isReady(): Boolean = architectLoaded && qwenLoaded

        @JavascriptInterface
        fun sendToArchitect(prompt: String, callbackId: String) {
            log("sendToArchitect called, len=${prompt.length}")
            lastArchitectPrompt = prompt
            sendToWebView(architectWebView, prompt, callbackId, "__architectCallback", false)
        }

        @JavascriptInterface
        fun sendToQwen(prompt: String, callbackId: String) {
            log("sendToQwen called, len=${prompt.length}")
            sendToWebView(qwenWebView, prompt, callbackId, "__qwenCallback", true)
        }

        @JavascriptInterface
        fun showArchitect() { runOnUiThread { showWebView("arch") } }
        @JavascriptInterface
        fun showQwen() { runOnUiThread { showWebView("qwen") } }
        @JavascriptInterface
        fun showUi() { runOnUiThread { showWebView("ui") } }

        @JavascriptInterface
        fun debugQwenDom() {
            qwenWebView.evaluateJavascript(
                """
                (function() {
                    const out = [];
                    const push = (label, els) => {
                        out.push(label + ': ' + els.length);
                        els.forEach((el, i) => {
                            const r = el.getBoundingClientRect();
                            out.push('  [' + i + '] tag=' + el.tagName +
                                ' ce=' + (el.getAttribute('contenteditable') || '') +
                                ' id=' + (el.id || '') +
                                ' cls=' + (el.className || '').toString().slice(0, 60) +
                                ' ph=' + (el.getAttribute('placeholder') || '') +
                                ' aria=' + (el.getAttribute('aria-label') || '') +
                                ' vis=' + (r.width > 0 && r.height > 0));
                        });
                    };
                    push('textarea', document.querySelectorAll('textarea'));
                    push('contenteditable', document.querySelectorAll('[contenteditable]'));
                    push('input', document.querySelectorAll('input'));
                    push('buttons', document.querySelectorAll('button, [role="button"]'));
                    return out.join('\n');
                })();
                """.trimIndent()
            ) { result ->
                val text = decodeJsString(result)
                log("QWEN DOM:\n$text")
                runOnUiThread {
                    uiWebView.evaluateJavascript(
                        "console.log(${JSONObject.quote("QWEN DOM:\n$text")});",
                        null
                    )
                }
            }
        }
    }

    private fun sendToWebView(
        target: WebView,
        prompt: String,
        callbackId: String,
        callbackName: String,
        useLastBlock: Boolean
    ) {
        runOnUiThread {
            lastAnswerText = ""
            stableCount = 0

            if (useLastBlock) {
                target.evaluateJavascript(
                    "(function(){var s=['[data-message-author-role=\"assistant\"]','.qwen-markdown','.markdown','.prose','.message-content'];var l='';for(const q of s){var b=document.querySelectorAll(q);if(b.length){var t=(b[b.length-1].innerText||b[b.length-1].textContent||'').trim();if(t.length>l.length)l=t;}}return l;})()"
                ) { r -> previousQwenAnswer = decodeJsString(r) }
            }

            waitForReadyBeforeSend(target, 0) {
                val js = buildSendJs(prompt)
                target.evaluateJavascript(js) { result ->
                    log("send result: $result")
                    if (result?.contains("no-input") == true || result?.contains("empty-input") == true) {
                        uiWebView.postDelayed({
                            val retryJs = buildSendJs(prompt)
                            target.evaluateJavascript(retryJs) { result2 ->
                                log("send retry result: $result2")
                                if (result2?.contains("no-input") == true || result2?.contains("empty-input") == true) {
                                    returnToUi(callbackId, "", "no-input", callbackName)
                                } else {
                                    waitForAnswer(target, callbackId, callbackName, 0, useLastBlock)
                                }
                            }
                        }, 1000)
                        return@evaluateJavascript
                    }
                    waitForAnswer(target, callbackId, callbackName, 0, useLastBlock)
                }
            }
        }
    }

    private fun waitForReadyBeforeSend(target: WebView, attempt: Int, onReady: () -> Unit) {
        if (attempt > 120) {
            onReady()
            return
        }
        val js = """
            (function() {
                const stopSelectors = [
                    'button[aria-label*="Stop" i]',
                    'button[aria-label*="Останов" i]',
                    'button[data-testid*="stop" i]'
                ];
                let generating = false;
                for (const sel of stopSelectors) {
                    try {
                        const els = document.querySelectorAll(sel);
                        for (const el of els) {
                            if (el.offsetParent !== null && !el.disabled) {
                                generating = true;
                                break;
                            }
                        }
                    } catch (e) {}
                    if (generating) break;
                }
                return generating ? 'busy' : 'ready';
            })();
        """.trimIndent()

        target.evaluateJavascript(js) { result ->
            val state = decodeJsString(result)
            if (state == "busy") {
                runOnUiThread {
                    uiWebView.postDelayed({
                        waitForReadyBeforeSend(target, attempt + 1, onReady)
                    }, 1000)
                }
            } else {
                runOnUiThread { onReady() }
            }
        }
    }

    private fun buildSendJs(prompt: String): String {
        val quotedPrompt = JSONObject.quote(prompt)
        return """
            (function() {
                const prompt = $quotedPrompt;
                function isUsable(el) {
                    if (!el) return false;
                    const r = el.getBoundingClientRect();
                    return r.width > 0 && r.height > 0 && !el.disabled;
                }

                try { window.scrollTo(0, document.body.scrollHeight); } catch (e) {}

                const selectors = [
                    'textarea[name="q"]',
                    'input[name="q"]',
                    'textarea',
                    '[contenteditable="true"]',
                    '[contenteditable]',
                    'div[role="textbox"]',
                    'input[type="text"]'
                ];
                let input = null;
                for (const sel of selectors) {
                    const els = document.querySelectorAll(sel);
                    for (const el of els) {
                        if (isUsable(el)) { input = el; break; }
                    }
                    if (input) break;
                }
                if (!input) {
                    const all = document.querySelectorAll('[contenteditable], textarea');
                    for (const el of all) {
                        if (el && (el.offsetWidth > 0 || el.offsetHeight > 0)) { input = el; break; }
                    }
                }
                if (!input) return 'no-input';

                try { input.scrollIntoView({block: 'center'}); } catch (e) {}
                input.focus();

                if (input.tagName === 'TEXTAREA' || input.tagName === 'INPUT') {
                    input.value = '';
                    input.dispatchEvent(new Event('input', {bubbles: true}));
                } else {
                    input.textContent = '';
                    input.dispatchEvent(new InputEvent('input', {bubbles: true, inputType: 'deleteContentBackward'}));
                }

                let inserted = false;
                try {
                    inserted = document.execCommand('insertText', false, prompt);
                } catch (e) {}
                if (!inserted) {
                    try {
                        const dt = new DataTransfer();
                        dt.setData('text/plain', prompt);
                        const pasteEv = new ClipboardEvent('paste', {clipboardData: dt, bubbles: true, cancelable: true});
                        input.dispatchEvent(pasteEv);
                    } catch (e) {}
                }

                input.dispatchEvent(new InputEvent('input', {bubbles: true, inputType: 'insertText', data: prompt}));

                const afterInsert = (input.value || input.textContent || '').trim();
                if (!afterInsert) return 'empty-input';

                const clickSend = () => {
                    const tryFind = (root) => {
                        if (!root) return null;
                        const selectors = [
                            'button[type="submit"]',
                            'button[aria-label*="Send" i]',
                            'button[aria-label*="Отправ" i]',
                            'button[data-testid*="send" i]',
                            'button[data-testid*="submit" i]',
                            'div[role="button"][aria-label*="Send" i]',
                            'div[role="button"][aria-label*="Отправ" i]'
                        ];
                        for (const sel of selectors) {
                            try {
                                const els = root.querySelectorAll(sel);
                                for (const el of els) {
                                    if (isUsable(el) && el.getAttribute('aria-disabled') !== 'true') {
                                        return el;
                                    }
                                }
                            } catch (e) {}
                        }
                        return null;
                    };

                    let btn = null;
                    let cur = input;
                    for (let i = 0; i < 8 && cur && !btn; i++) {
                        cur = cur.parentElement;
                        btn = tryFind(cur);
                    }

                    if (btn) {
                        btn.click();
                        return 'clicked';
                    }

                    input.focus();
                    const ev = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true});
                    input.dispatchEvent(ev);
                    const ev2 = new KeyboardEvent('keypress', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true});
                    input.dispatchEvent(ev2);
                    const ev3 = new KeyboardEvent('keyup', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true});
                    input.dispatchEvent(ev3);
                    return 'enter';
                };

                setTimeout(clickSend, 250);
                return 'sent';
            })();
        """.trimIndent()
    }

    private fun waitForAnswer(
        target: WebView,
        callbackId: String,
        callbackName: String,
        attempt: Int,
        useLastBlock: Boolean
    ) {
        if (attempt > 360) {
            lastAnswerText = ""
            stableCount = 0
            returnToUi(callbackId, "", "timeout", callbackName)
            return
        }
        val js = """
            (function() {
                const selectors = [
                    '[data-message-author-role="assistant"]',
                    '.qwen-markdown',
                    '.markdown',
                    '.prose',
                    '.message-content',
                    '[data-attrid]',
                    '.MjjYud',
                    '[data-snc]',
                    'div[jsname]'
                ];
                let best = '';
                let last = '';
                for (const sel of selectors) {
                    const blocks = document.querySelectorAll(sel);
                    for (const b of blocks) {
                        const t = (b.innerText || b.textContent || '').trim();
                        if (t.length > best.length) best = t;
                        if (t.length > 0) last = t;
                    }
                }
                const useLast = ${if (useLastBlock) "true" else "false"};
                const text = useLast ? last : best;

                const stopSelectors = [
                    'button[aria-label*="Stop" i]',
                    'button[aria-label*="Останов" i]',
                    'button[data-testid*="stop" i]',
                    'div[role="button"][aria-label*="Stop" i]'
                ];
                let generating = false;
                for (const sel of stopSelectors) {
                    try {
                        const els = document.querySelectorAll(sel);
                        for (const el of els) {
                            if (el.offsetParent !== null && !el.disabled) {
                                generating = true;
                                break;
                            }
                        }
                    } catch (e) {}
                    if (generating) break;
                }
                return JSON.stringify({text: text, generating: generating});
            })();
        """.trimIndent()

        target.evaluateJavascript(js) { result ->
            val raw = decodeJsString(result)
            val json: JSONObject? = try { JSONObject(raw) } catch (e: Exception) { null }
            val text = json?.optString("text", "") ?: ""
            val generating = json?.optBoolean("generating", false) ?: false

            val isEchoArch = !useLastBlock && lastArchitectPrompt.isNotEmpty() &&
                (text == lastArchitectPrompt || text.contains(lastArchitectPrompt.take(40)))

            val isOldQwen = useLastBlock && previousQwenAnswer.isNotEmpty() && text == previousQwenAnswer

            if (text.length > 40 && !generating && !isOldQwen && !isEchoArch &&
                !text.contains("Думает") && !text.contains("Thinking")) {
                if (text == lastAnswerText) {
                    stableCount++
                    if (stableCount >= 4) {
                        lastAnswerText = ""
                       stableCount = 0
                        if (useLastBlock) previousQwenAnswer = text
                        returnToUi(callbackId, text, "ok", callbackName)
                        return@evaluateJavascript
                    }
                } else {
                    lastAnswerText = text
                    stableCount = 0
                }
            } else {
                lastAnswerText = text
                stableCount = 0
            }

            runOnUiThread {
                uiWebView.postDelayed({
                    waitForAnswer(target, callbackId, callbackName, attempt + 1, useLastBlock)
                }, 500)
            }
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw == null || raw == "null") return ""
        return try {
            JSONObject("{\"v\":$raw}").getString("v")
        } catch (e: Exception) {
            raw
        }
    }

    private fun returnToUi(callbackId: String, text: String, status: String, callbackName: String) {
        runOnUiThread {
            val js = "window.$callbackName && window.$callbackName(${JSONObject.quote(callbackId)}, ${JSONObject.quote(text)}, ${JSONObject.quote(status)});"
            uiWebView.evaluateJavascript(js, null)
            log("returned to UI: status=$status len=${text.length}")
        }
    }
}
