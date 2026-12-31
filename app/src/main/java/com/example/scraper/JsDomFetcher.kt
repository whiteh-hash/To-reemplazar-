package com.example.scraper

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

class JsDomFetcher(private val context: Context) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun fetchRenderedHtml(url: String, timeoutMs: Long = 9500L): String? {
        if (!url.startsWith("https://")) return null
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { continuation ->
                    val webView = WebView(context.applicationContext)
                    var completed = false

                    fun cleanup() {
                        runCatching {
                            webView.stopLoading()
                            webView.clearHistory()
                            webView.clearCache(true)
                            webView.destroy()
                        }
                    }

                    fun finish(value: String?) {
                        if (completed) return
                        completed = true
                        cleanup()
                        if (continuation.isActive) {
                            continuation.resume(value)
                        }
                    }

                    CookieManager.getInstance().setAcceptCookie(false)
                    webView.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        databaseEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        blockNetworkImage = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        userAgentString = WebScraperEngine.MOBILE_USER_AGENT
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val target = request?.url?.toString() ?: return true
                            return !target.startsWith("https://")
                        }

                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            view?.postDelayed({
                                if (completed) return@postDelayed
                                view.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                                    val unescaped = runCatching {
                                        JSONTokener(raw).nextValue() as? String
                                    }.getOrNull()
                                    finish(unescaped)
                                }
                            }, 1200L)
                        }
                    }

                    continuation.invokeOnCancellation {
                        cleanup()
                    }

                    runCatching {
                        webView.loadUrl(url)
                    }.onFailure {
                        finish(null)
                    }
                }
            }
        }
    }
}
