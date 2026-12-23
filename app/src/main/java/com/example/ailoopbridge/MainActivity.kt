package com.example.ailoopbridge

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var uiWebView: WebView
    private lateinit var architectWebView: WebView
    private lateinit var qwenWebView: WebView

    private var architectLoaded = false
    private var qwenLoaded = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        uiWebView = WebView(this)
        setContentView(uiWebView)

        setupWebView(uiWebView)
        uiWebView.addJavascriptInterface(Bridge(), "AndroidBridge")
        uiWebView.loadUrl("file:///android_asset/www/index.html")

        architectWebView = WebView(this)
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
        architectWebView.loadUrl("https://gemini.google.com")

        qwenWebView = WebView(this)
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

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(uiWebView, true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(architectWebView, true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(qwenWebView, true)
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
            sendToWebView(architectWebView, prompt, callbackId, "__architectCallback")
        }

        @JavascriptInterface
        fun sendToQwen(prompt: String, callbackId: String) {
            log("sendToQwen called, len=${prompt.length}")
            sendToWebView(qwenWebView, prompt, callbackId, "__qwenCallback")
        }
    }

    private fun sendToWebView(target: WebView, prompt: String, callbackId: String, callbackName: String) {
        runOnUiThread {
            val js = buildSendJs(prompt)
            target.evaluateJavascript(js) { result ->
                log("send result: $result")
                if (result?.contains("no-input") == true) {
                    returnToUi(callbackId, "", "no-input", callbackName)
                    return@evaluateJavascript
                }
                waitForAnswer(target, callbackId, callbackName, 0)
            }
        }
    }

    private fun buildSendJs(prompt: String): String {
        val quotedPrompt = JSONObject.quote(prompt)
        return """
            (function() {
                const prompt = $quotedPrompt;
                const selectors = [
                    'textarea',
                    '[contenteditable="true"]',
                    'div[role="textbox"]',
                    'input[type="text"]'
                ];
                let input = null;
                for (const sel of selectors) {
                    const els = document.querySelectorAll(sel);
                    for (const el of els) {
                        if (el.offsetParent !== null) { input = el; break; }
                    }
                    if (input) break;
                }
                if (!input) return 'no-input';
                input.focus();
                if (input.tagName === 'TEXTAREA' || input.tagName === 'INPUT') {
                    input.value = prompt;
                    input.dispatchEvent(new Event('input', {bubbles: true}));
                } else {
                    input.textContent = prompt;
                    input.dispatchEvent(new InputEvent('input', {bubbles: true, inputType: 'insertText', data: prompt}));
                }
                const btnSelectors = [
                    'button[type="submit"]',
                    'button[aria-label*="Send"]',
                    'button[aria-label*="Отправить"]',
                    'button[data-testid*="send"]',
                    'button[data-testid*="submit"]'
                ];
                let btn = null;
                for (const sel of btnSelectors) {
                    const els = document.querySelectorAll(sel);
                    for (const el of els) {
                        if (el.offsetParent !== null && !el.disabled) { btn = el; break; }
                    }
                    if (btn) break;
                }
                if (btn) btn.click();
                return 'sent';
            })();
        """.trimIndent()
    }

    private fun waitForAnswer(target: WebView, callbackId: String, callbackName: String, attempt: Int) {
        if (attempt > 240) {
            returnToUi(callbackId, "", "timeout", callbackName)
            return
        }
        val js = """
            (function() {
                const blocks = document.querySelectorAll('[data-message-author-role="assistant"], .markdown, .prose, .message-content, .qwen-markdown');
                if (!blocks || blocks.length === 0) return '';
                const last = blocks[blocks.length - 1];
                return (last.innerText || last.textContent || '').trim();
            })();
        """.trimIndent()

        target.evaluateJavascript(js) { result ->
            val text = decodeJsString(result)
            if (text.length > 20 && !text.contains("Думает") && !text.contains("Thinking")) {
                returnToUi(callbackId, text, "ok", callbackName)
            } else {
                runOnUiThread {
                    uiWebView.postDelayed({
                        waitForAnswer(target, callbackId, callbackName, attempt + 1)
                    }, 500)
                }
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
