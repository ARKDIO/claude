package com.arkdio.ytdownloader

import android.content.Context
import android.webkit.CookieManager
import java.io.File

/**
 * Keeps the Instagram login cookies (captured from the in-app login WebView) in the app's
 * private storage as a Netscape cookie file, which yt-dlp reads with `--cookies`.
 * The password is never seen or stored by the app — only the session cookies Instagram sets.
 */
object InstagramSession {
    private const val FILE_NAME = "instagram_cookies.txt"
    private const val SITE = "https://www.instagram.com"

    fun cookieFile(context: Context) = File(context.filesDir, FILE_NAME)

    fun isLoggedIn(context: Context) = cookieFile(context).let { it.exists() && it.length() > 0 }

    fun isInstagramUrl(url: String) = Regex("""^https?://([\w-]+\.)*instagram\.com/""", RegexOption.IGNORE_CASE)
        .containsMatchIn(url)

    /** Returns true once the WebView holds a logged-in Instagram session and it was saved. */
    fun captureFromWebView(context: Context): Boolean {
        val raw = CookieManager.getInstance().getCookie(SITE) ?: return false
        val cookies = raw.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
            }
        if (cookies.none { it.first == "sessionid" && it.second.isNotEmpty() }) return false

        val expiry = System.currentTimeMillis() / 1000 + 365L * 24 * 60 * 60
        val text = buildString {
            append("# Netscape HTTP Cookie File\n")
            cookies.forEach { (name, value) ->
                append(".instagram.com\tTRUE\t/\tTRUE\t$expiry\t$name\t$value\n")
            }
        }
        val file = cookieFile(context)
        file.writeText(text)
        file.setReadable(false, false)
        file.setReadable(true, true)
        return true
    }

    fun logout(context: Context) {
        cookieFile(context).delete()
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
    }
}
