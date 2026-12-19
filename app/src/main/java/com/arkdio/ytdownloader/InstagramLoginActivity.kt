package com.arkdio.ytdownloader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arkdio.ytdownloader.ui.AppTheme
import com.arkdio.ytdownloader.ui.LocalPalette

/** Shows Instagram's own login page; once a session cookie appears it is saved and we close. */
class InstagramLoginActivity : ComponentActivity() {

    private var loadProgress by mutableStateOf(0)
    private var loadError by mutableStateOf<String?>(null)
    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            AppTheme {
                val p = LocalPalette.current
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(p.bg)
                        .safeDrawingPadding(),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "인스타그램 로그인",
                            color = p.title, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "닫기",
                            color = p.sub, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { finish() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                    if (loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = p.blue, trackColor = p.bg,
                        )
                    }
                    Box(Modifier.fillMaxSize()) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx -> createWebView(ctx).also { webView = it } },
                        )
                        loadError?.let { msg ->
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .background(p.bg)
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "페이지를 열지 못했어요\n$msg",
                                    color = p.body, fontSize = 15.sp, textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 80.dp),
                                )
                                Text(
                                    "다시 시도",
                                    color = p.onBlue, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(top = 24.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.blue)
                                        .clickable {
                                            loadError = null
                                            webView?.loadUrl(LOGIN_URL)
                                        }
                                        .padding(horizontal = 28.dp, vertical = 14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val wv = webView
        if (wv != null && wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(ctx: Context) = WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.WHITE)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        // Present as regular mobile Chrome: drop the WebView markers Instagram may reject.
        settings.userAgentString = settings.userAgentString
            .replace("; wv", "")
            .replace(Regex("""\s?Version/[\d.]+"""), "")

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                loadProgress = newProgress
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // Instagram's login may hop through Meta / Facebook pages, so any web page may load.
                // Only app links (intent://, instagram://, fb://) are ignored — they would leave the app.
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
                if (request.isForMainFrame) {
                    loadError = "인터넷 연결을 확인해 주세요 (${err.description})"
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                CookieManager.getInstance().flush()
                if (InstagramSession.captureFromWebView(this@InstagramLoginActivity)) {
                    Toast.makeText(this@InstagramLoginActivity, "인스타그램에 로그인했어요", Toast.LENGTH_SHORT).show()
                    setResult(RESULT_OK)
                    finish()
                }
            }
        }
        loadUrl(LOGIN_URL)
    }

    private companion object {
        const val LOGIN_URL = "https://www.instagram.com/accounts/login/"
    }
}
