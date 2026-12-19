package com.personal.cleanview

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder

class MainActivity : Activity() {

    private data class Fav(val title: String, val url: String)

    private lateinit var web: WebView
    private lateinit var urlBar: EditText
    private lateinit var btnFav: TextView
    private lateinit var btnHide: TextView
    private lateinit var loadingBar: View
    private lateinit var overlay: HideOverlayView
    private lateinit var home: HomeView

    /** 홈 화면(썸네일 그리드)이 보이는 중인지 */
    private var homeVisible = true
    /** 홈에서 페이지로 들어갈 때: 이전 기록을 지워 뒤로가기가 홈으로 돌아오게 함 */
    private var clearHistoryPending = false

    private lateinit var prefs: SharedPreferences
    private lateinit var hidePrefs: SharedPreferences
    private lateinit var jsSelect: String
    private lateinit var jsInject: String
    private lateinit var jsVideo: String

    // 영상 다운로드용: 마지막 터치 위치, 두 손가락 누르기 상태, 페이지에서 감지된 영상 주소
    private var lastX = 0f
    private var lastY = 0f
    private var twoValid = false
    private val twoStart = FloatArray(4)
    private val mediaUrls = ArrayList<String>()

    /** 인증서 문제를 알고도 "계속 열기"를 고른 사이트 (앱을 켜 둔 동안만 기억) */
    private val sslAllowed = HashSet<String>()

    @Volatile
    private var adBlock = true
    private var hideMode = false
    private var lastToastAt = 0L
    private val handler = Handler(Looper.getMainLooper())

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    // ───────────────────────── 생명주기 ─────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("cleanview", MODE_PRIVATE)
        hidePrefs = getSharedPreferences("hide_rules", MODE_PRIVATE)
        adBlock = prefs.getBoolean(KEY_ADBLOCK, true)
        jsSelect = assets.open("cv_select.js").bufferedReader().use { it.readText() }.trim()
        jsInject = assets.open("cv_inject.js").bufferedReader().use { it.readText() }.trim()
        jsVideo = assets.open("cv_video.js").bufferedReader().use { it.readText() }.trim()

        web = findViewById(R.id.webView)
        urlBar = findViewById(R.id.urlBar)
        btnFav = findViewById(R.id.btnFav)
        btnHide = findViewById(R.id.btnHide)
        loadingBar = findViewById(R.id.loadingBar)
        overlay = findViewById(R.id.hideOverlay)

        setupWebView()
        setupBar()

        home = findViewById(R.id.homeView)
        home.userAgent = web.settings.userAgentString
        home.onOpen = { openFromHome(it) }

        // 앱을 켜면 홈 화면에서 시작 (다른 앱에서 링크로 열었을 때만 바로 그 페이지)
        val intentUrl = viewUrl(intent)
        when {
            intentUrl != null -> openFromHome(intentUrl)
            savedInstanceState != null && !savedInstanceState.getBoolean("home", true) &&
                web.restoreState(savedInstanceState) != null -> showHome(false)
            else -> showHome(true)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_INSTALL_STATUS) {
            onInstallStatus(intent)
            return
        }
        setIntent(intent)
        viewUrl(intent)?.let {
            setHideMode(false)
            navigate(it)
        }
    }

    private fun viewUrl(i: Intent?): String? {
        if (i?.action != Intent.ACTION_VIEW) return null
        val u = i.data ?: return null
        return if (u.scheme == "http" || u.scheme == "https") u.toString() else null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("home", homeVisible)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (!homeVisible) web.onResume()
    }

    override fun onPause() {
        saveLastUrl(web.url)
        CookieManager.getInstance().flush()
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            customView != null -> web.webChromeClient?.onHideCustomView()
            hideMode -> setHideMode(false)
            urlBar.hasFocus() -> leaveUrlBar()
            homeVisible -> super.onBackPressed()
            web.canGoBack() -> web.goBack()
            else -> showHome(true)
        }
    }

    // ───────────────────────── 상단 바 ─────────────────────────

    private fun setupBar() {
        findViewById<View>(R.id.btnBack).setOnClickListener {
            if (!homeVisible) {
                if (web.canGoBack()) web.goBack() else showHome(true)
            }
        }

        urlBar.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                val input = urlBar.text.toString().trim()
                leaveUrlBar()
                if (input.isNotEmpty()) navigate(toUrl(input))
                true
            } else false
        }
        urlBar.setOnFocusChangeListener { _, has ->
            if (!has) urlBar.setText(if (homeVisible) "" else web.url ?: "")
        }

        btnFav.setOnClickListener { showFavorites() }
        btnFav.setOnLongClickListener { showFavorites(); true }
        btnHide.setOnClickListener { if (!homeVisible) setHideMode(!hideMode) }
        findViewById<View>(R.id.btnMenu).setOnClickListener { showMenu(it) }

        overlay.onSelect = { r ->
            val js = "$jsSelect(${r.left},${r.top},${r.right},${r.bottom},${web.width})"
            val host = hostKey(web.url)
            web.evaluateJavascript(js) { res ->
                val found = try { JSONArray(res) } catch (e: Exception) { JSONArray() }
                if (found.length() == 0) {
                    toast("숨길 요소를 찾지 못했어요. 조금 더 딱 맞게 드래그해 보세요")
                } else {
                    if (host != null) {
                        val rules = loadRules(host)
                        for (i in 0 until found.length()) {
                            val s = found.optString(i)
                            if (s.isNotEmpty() && s !in rules) rules.add(s)
                        }
                        saveRules(host, rules)
                        injectHide(web.url)
                    }
                    toast("${found.length()}개 숨겼어요")
                }
            }
        }
    }

    // ───────────────────────── 홈 화면 ─────────────────────────

    private fun showHome(on: Boolean) {
        homeVisible = on
        home.visibility = if (on) View.VISIBLE else View.GONE
        if (on) {
            setHideMode(false)
            web.stopLoading()
            web.onPause() // 홈에 있는 동안 뒤에서 영상·소리가 계속 나오지 않게
            loadingBar.visibility = View.INVISIBLE
            if (!urlBar.hasFocus()) urlBar.setText("")
        } else {
            web.onResume()
            if (!urlBar.hasFocus()) urlBar.setText(web.url ?: "")
        }
        updateStar()
    }

    /** 홈에서 페이지로 들어가기: 뒤로가기를 누르면 홈으로 돌아옴 */
    private fun openFromHome(url: String) {
        clearHistoryPending = true
        showHome(false)
        urlBar.setText(url)
        web.loadUrl(url)
    }

    /** 홈이 보이는 중이면 홈에서 들어가는 것으로, 아니면 현재 화면에서 이동 */
    private fun navigate(url: String) {
        if (homeVisible) openFromHome(url) else web.loadUrl(url)
    }

    private fun leaveUrlBar() {
        urlBar.clearFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(urlBar.windowToken, 0)
        web.requestFocus()
    }

    /** 주소 형태면 주소로, 아니면 구글 검색 */
    private fun toUrl(input: String): String {
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*").matches(input)) return input
        if (input.startsWith("about:") || input.startsWith("data:")) return input
        val looksLikeHost = !input.contains(' ') &&
            Regex("^(localhost|[\\w-]+(\\.[\\w-]+)+)(:\\d+)?([/?#].*)?$").matches(input)
        return if (looksLikeHost) "https://$input"
        else "https://www.google.com/search?q=" + URLEncoder.encode(input, "UTF-8")
    }

    private fun showProgress(p: Int) {
        if (homeVisible) {
            loadingBar.visibility = View.INVISIBLE
            return
        }
        if (p >= 100) {
            loadingBar.visibility = View.INVISIBLE
        } else {
            loadingBar.pivotX = 0f
            loadingBar.scaleX = p.coerceAtLeast(5) / 100f
            loadingBar.visibility = View.VISIBLE
        }
    }

    private fun onUrlChanged(url: String?) {
        if (homeVisible) return
        if (!urlBar.hasFocus()) urlBar.setText(url ?: "")
        updateStar()
        saveLastUrl(url)
    }

    private fun saveLastUrl(url: String?) {
        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
            prefs.edit().putString(KEY_LAST_URL, url).apply()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** 차단 알림은 연달아 뜨지 않게 간격을 둠 */
    private fun blockedToast(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastToastAt < 2500) return
        lastToastAt = now
        toast(msg)
    }

    // ───────────────────────── 메뉴 ─────────────────────────

    private fun showMenu(anchor: View) {
        val host = if (homeVisible) null else hostKey(web.url)
        val count = if (host != null) loadRules(host).size else 0
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 8, 0, "홈").isEnabled = !homeVisible
        menu.menu.add(0, 1, 0, "새로고침").isEnabled = !homeVisible
        menu.menu.add(0, 2, 1, "앞으로").isEnabled = !homeVisible && web.canGoForward()
        menu.menu.add(0, 3, 2, "마지막 숨김 되돌리기").isEnabled = count > 0
        menu.menu.add(0, 4, 3, "이 사이트 숨김 초기화 (${count}개)").isEnabled = count > 0
        menu.menu.add(0, 5, 4, if (adBlock) "광고 서버 차단: 켜짐" else "광고 서버 차단: 꺼짐")
        menu.menu.add(0, 6, 5, "즐겨찾기 목록")
        menu.menu.add(0, 9, 5, "홈 화면 칸 수")
        menu.menu.add(0, 7, 6, "앱 업데이트 (현재 v${currentVersionName()})")
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> web.reload()
                2 -> web.goForward()
                3 -> if (host != null) {
                    val rules = loadRules(host)
                    if (rules.isNotEmpty()) {
                        rules.removeAt(rules.size - 1)
                        saveRules(host, rules)
                        toast("마지막 숨김을 되돌렸어요")
                        web.reload()
                    }
                }
                4 -> if (host != null) {
                    AlertDialog.Builder(this)
                        .setMessage("이 사이트에서 숨긴 ${count}개를 모두 되살릴까요?")
                        .setPositiveButton("초기화") { _, _ ->
                            saveRules(host, mutableListOf())
                            toast("숨김을 초기화했어요")
                            web.reload()
                        }
                        .setNegativeButton("취소", null)
                        .show()
                }
                5 -> {
                    adBlock = !adBlock
                    prefs.edit().putBoolean(KEY_ADBLOCK, adBlock).apply()
                    toast(if (adBlock) "광고 서버 차단을 켰어요" else "광고 서버 차단을 껐어요")
                    web.reload()
                }
                6 -> showFavorites()
                7 -> checkUpdate()
                8 -> showHome(true)
                9 -> home.askColumns()
            }
            true
        }
        menu.show()
    }

    // ───────────────────────── 즐겨찾기 ─────────────────────────

    private fun loadFavs(): MutableList<Fav> {
        val out = mutableListOf<Fav>()
        try {
            val arr = JSONArray(prefs.getString(KEY_FAVS, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Fav(o.optString("title"), o.optString("url")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveFavs(list: List<Fav>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("title", it.title).put("url", it.url)) }
        prefs.edit().putString(KEY_FAVS, arr.toString()).apply()
    }

    private fun isFavorite(url: String?) = url != null && loadFavs().any { it.url == url }

    /** 이름 입력창. 확인하면 입력한 이름을 넘겨줌 */
    private fun askFavName(title: String, initial: String, onDone: (String) -> Unit) {
        val d = resources.displayMetrics.density
        val input = EditText(this).apply {
            setText(initial)
            setSingleLine()
            hint = "이름"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(120, 120, 120))
            selectAll()
        }
        val box = FrameLayout(this).apply {
            setPadding((22 * d).toInt(), (8 * d).toInt(), (22 * d).toInt(), 0)
            addView(input)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("저장") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) toast("이름을 입력해 주세요") else onDone(name)
            }
            .setNegativeButton("취소", null)
            .create()
        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        input.requestFocus()
    }

    /** 현재 페이지를 이름을 입력받아 즐겨찾기에 추가 */
    private fun addCurrentToFavs(list: MutableList<Fav>, onAdded: () -> Unit) {
        val url = if (homeVisible) null else web.url
        if (url.isNullOrEmpty() || url == "about:blank") {
            toast("추가할 페이지가 없어요")
            return
        }
        if (list.any { it.url == url }) {
            toast("이미 즐겨찾기에 있어요")
            return
        }
        askFavName("즐겨찾기 이름", web.title?.takeIf { it.isNotBlank() } ?: "") { name ->
            list.add(Fav(name, url))
            saveFavs(list)
            updateStar()
            onAdded()
        }
    }

    private fun updateStar() {
        if (!homeVisible && isFavorite(web.url)) {
            btnFav.text = "★"
            btnFav.setTextColor(Color.rgb(255, 214, 0))
        } else {
            btnFav.text = "☆"
            btnFav.setTextColor(Color.WHITE)
        }
    }

    private fun showFavorites() {
        val list = loadFavs()
        val adapter = object : BaseAdapter() {
            override fun getCount() = list.size
            override fun getItem(position: Int) = list[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val dd = resources.displayMetrics.density
                val row = (convertView as? FrameLayout) ?: FrameLayout(this@MainActivity).apply {
                    setPadding((16 * dd).toInt(), (4 * dd).toInt(), (16 * dd).toInt(), (4 * dd).toInt())
                    addView(TextView(this@MainActivity).apply {
                        textSize = 15f
                        setTextColor(Color.WHITE)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding((16 * dd).toInt(), 0, (16 * dd).toInt(), 0)
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(Color.rgb(38, 38, 40))
                            cornerRadius = 12 * dd
                        }
                    }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (44 * dd).toInt()))
                }
                (row.getChildAt(0) as TextView).text = list[position].title
                return row
            }
        }

        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()

        // 제목 줄: "즐겨찾기" + 오른쪽 [+] (현재 페이지 추가)
        val plus = TextView(this).apply {
            text = "+"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            contentDescription = "현재 페이지 추가"
            val tv = android.util.TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
            setBackgroundResource(tv.resourceId)
        }
        val titleRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(px(24), px(14), px(10), px(4))
            addView(TextView(this@MainActivity).apply {
                text = "즐겨찾기"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            }, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(plus, android.widget.LinearLayout.LayoutParams(px(52), px(48)))
        }

        val lv = ListView(this)
        lv.adapter = adapter
        lv.divider = null
        lv.setPadding(0, px(6), 0, px(6))
        lv.clipToPadding = false
        val empty = TextView(this).apply {
            text = "아직 즐겨찾기가 없어요\n오른쪽 위 + 를 누르면 지금 페이지가 추가돼요"
            setTextColor(Color.rgb(140, 140, 140))
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setPadding(px(24), px(28), px(24), px(28))
        }
        val body = FrameLayout(this).apply {
            addView(lv)
            addView(empty)
        }
        lv.emptyView = empty

        val dlg = AlertDialog.Builder(this)
            .setCustomTitle(titleRow)
            .setView(body)
            .setNegativeButton("닫기", null)
            .create()
        plus.setOnClickListener {
            addCurrentToFavs(list) { adapter.notifyDataSetChanged() }
        }
        lv.setOnItemClickListener { _, _, pos, _ ->
            dlg.dismiss()
            navigate(list[pos].url)
        }
        lv.setOnItemLongClickListener { _, _, pos, _ ->
            val f = list[pos]
            AlertDialog.Builder(this)
                .setTitle(f.title)
                .setItems(arrayOf("이름 바꾸기", "삭제")) { _, which ->
                    if (which == 0) {
                        askFavName("이름 바꾸기", f.title) { name ->
                            list[list.indexOf(f)] = Fav(name, f.url)
                            saveFavs(list)
                            adapter.notifyDataSetChanged()
                        }
                    } else {
                        list.remove(f)
                        saveFavs(list)
                        adapter.notifyDataSetChanged()
                        updateStar()
                    }
                }
                .show()
            true
        }
        dlg.show()
    }

    // ───────────────────────── 숨김 규칙 ─────────────────────────

    private fun setHideMode(on: Boolean) {
        if (hideMode == on) return
        hideMode = on
        overlay.visibility = if (on) View.VISIBLE else View.GONE
        btnHide.setTextColor(if (on) Color.rgb(255, 59, 48) else Color.WHITE)
        if (on) leaveUrlBar()
    }

    private fun hostKey(url: String?): String? {
        if (url == null) return null
        val h = try { Uri.parse(url).host } catch (_: Exception) { null } ?: return null
        return h.lowercase().removePrefix("www.").ifEmpty { null }
    }

    private fun loadRules(host: String): MutableList<String> {
        val out = mutableListOf<String>()
        try {
            val arr = JSONArray(hidePrefs.getString(host, "[]"))
            for (i in 0 until arr.length()) out.add(arr.getString(i))
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveRules(host: String, rules: List<String>) {
        if (rules.isEmpty()) hidePrefs.edit().remove(host).apply()
        else hidePrefs.edit().putString(host, JSONArray(rules).toString()).apply()
    }

    /** 저장된 선택자를 현재 문서에 주입 (로딩 중 여러 번 호출됨) */
    private fun injectHide(url: String?) {
        val host = hostKey(url) ?: return
        val raw = hidePrefs.getString(host, null) ?: return
        web.evaluateJavascript("$jsInject($raw)", null)
    }

    // ───────────────────────── WebView ─────────────────────────

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(web, true)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = userAgentString.replace("; wv", "").replace(" Version/4.0", "")
        }
        web.setBackgroundColor(Color.BLACK)

        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                synchronized(mediaUrls) { mediaUrls.clear() }
                showProgress(5)
                onUrlChanged(url)
                injectHide(url)
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                injectHide(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                showProgress(100)
                injectHide(url)
                onUrlChanged(view.url)
                CookieManager.getInstance().flush()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                if (clearHistoryPending && url != "about:blank") {
                    clearHistoryPending = false
                    view.clearHistory()
                }
                onUrlChanged(url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                when ((uri.scheme ?: "").lowercase()) {
                    "http", "https", "about", "data", "blob", "javascript" -> return false
                    "tel", "mailto", "sms" -> {
                        if (request.hasGesture()) {
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, uri))
                            } catch (_: Exception) {
                                toast("열 수 있는 앱이 없어요")
                            }
                        }
                        return true
                    }
                    "intent" -> {
                        val fallback = intentFallback(uri.toString())
                        if (fallback != null && request.isForMainFrame) view.loadUrl(fallback)
                        else blockedToast("외부 앱 실행을 차단했어요")
                        return true
                    }
                    else -> {
                        blockedToast("외부 앱 실행을 차단했어요")
                        return true
                    }
                }
            }

            override fun onReceivedSslError(
                view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError
            ) {
                val host = try { Uri.parse(error.url).host } catch (_: Exception) { null }
                val pageHost = try { Uri.parse(view.url).host } catch (_: Exception) { null }
                when {
                    host != null && host in sslAllowed -> handler.proceed()
                    // 페이지 자체가 아닌 하위 리소스의 인증서 오류는 조용히 막음
                    host == null || isFinishing || (pageHost != null && host != pageHost) -> handler.cancel()
                    else -> AlertDialog.Builder(this@MainActivity)
                        .setTitle("보안 인증서 문제")
                        .setMessage("$host 의 보안 인증서를 확인할 수 없어요.\n그래도 열까요?")
                        .setPositiveButton("계속 열기") { _, _ ->
                            sslAllowed.add(host)
                            handler.proceed()
                        }
                        .setNegativeButton("취소") { _, _ -> handler.cancel() }
                        .setOnCancelListener { handler.cancel() }
                        .show()
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView, handler: android.webkit.HttpAuthHandler, host: String?, realm: String?
            ) {
                if (isFinishing) {
                    handler.cancel()
                    return
                }
                val d = resources.displayMetrics.density
                val user = EditText(this@MainActivity).apply { hint = "아이디"; setSingleLine() }
                val pass = EditText(this@MainActivity).apply {
                    hint = "비밀번호"
                    setSingleLine()
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                val box = android.widget.LinearLayout(this@MainActivity).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    setPadding((22 * d).toInt(), (8 * d).toInt(), (22 * d).toInt(), 0)
                    addView(user)
                    addView(pass)
                }
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("로그인 필요")
                    .setMessage(host ?: "")
                    .setView(box)
                    .setPositiveButton("확인") { _, _ ->
                        handler.proceed(user.text.toString(), pass.text.toString())
                    }
                    .setNegativeButton("취소") { _, _ -> handler.cancel() }
                    .setOnCancelListener { handler.cancel() }
                    .show()
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (request.isForMainFrame) return null
                val host = request.url.host?.lowercase() ?: return null
                val path = request.url.path?.lowercase() ?: ""
                if (VIDEO_EXT.any { path.endsWith(it) }) {
                    synchronized(mediaUrls) {
                        val u = request.url.toString()
                        mediaUrls.remove(u)
                        mediaUrls.add(u)
                        if (mediaUrls.size > 10) mediaUrls.removeAt(0)
                    }
                }
                if (!adBlock) return null
                return if (isAdHost(host)) emptyResponse() else null
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                showProgress(newProgress)
                if (newProgress in 30..99) injectHide(view.url)
            }

            override fun onCreateWindow(
                view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message
            ): Boolean {
                if (!isUserGesture) {
                    blockedToast("팝업을 차단했어요")
                    return false
                }
                // 새 창이 어디로 가려는지 임시 WebView로 주소만 받아낸 뒤 판단
                val probe = WebView(this@MainActivity)
                var handled = false
                fun decide(target: String?) {
                    if (handled) return
                    handled = true
                    handler.post {
                        probe.stopLoading()
                        probe.destroy()
                        val cur = web.url
                        val targetHost = try { Uri.parse(target).host?.lowercase() } catch (_: Exception) { null }
                        val allowed = target != null && isHttp(target) &&
                            (sameSite(cur, target) || (targetHost != null && !isAdHost(targetHost)))
                        if (allowed && target != null) {
                            web.loadUrl(target)
                        } else {
                            blockedToast("새 창을 차단했어요")
                        }
                    }
                }
                probe.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                        decide(r.url.toString())
                        return true
                    }

                    override fun onPageStarted(v: WebView, url: String?, favicon: Bitmap?) {
                        if (url != null && url != "about:blank") decide(url)
                    }
                }
                handler.postDelayed({ decide(null) }, 4000)
                (resultMsg.obj as WebView.WebViewTransport).webView = probe
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowFileChooser(
                view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(params.createIntent(), REQ_FILE)
                    true
                } catch (_: Exception) {
                    fileCallback = null
                    toast("파일 선택 앱을 열 수 없어요")
                    false
                }
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                view.setBackgroundColor(Color.BLACK)
                (window.decorView as FrameLayout).addView(
                    view, FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }

            override fun onHideCustomView() {
                val v = customView ?: return
                (window.decorView as FrameLayout).removeView(v)
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            }
        }

        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
    }

    // ───────────────────────── 앱 업데이트 ─────────────────────────

    private fun currentVersionCode(): Int = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0).versionCode
    } catch (_: Exception) { 0 }

    private fun currentVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }

    private fun openHttp(url: String): java.net.HttpURLConnection {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.useCaches = false
        c.setRequestProperty("Cache-Control", "no-cache")
        return c
    }

    /** GitHub의 version.json을 읽어 새 버전이 있으면 받아서 설치 */
    private fun checkUpdate() {
        toast("업데이트를 확인하는 중이에요")
        Thread {
            try {
                val c = openHttp("$UPDATE_BASE/version.json?t=${System.currentTimeMillis()}")
                val text = c.inputStream.bufferedReader().use { it.readText() }
                val o = JSONObject(text)
                val code = o.getInt("versionCode")
                val name = o.optString("versionName")
                val notes = o.optString("notes")
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    if (code <= currentVersionCode()) {
                        toast("이미 최신 버전이에요 (v${currentVersionName()})")
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("새 버전 v$name")
                            .setMessage((if (notes.isNotEmpty()) "$notes\n\n" else "") + "지금 업데이트할까요?")
                            .setPositiveButton("업데이트") { _, _ -> downloadAndInstall() }
                            .setNegativeButton("나중에", null)
                            .show()
                    }
                }
            } catch (e: java.io.FileNotFoundException) {
                runOnUiThread { toast("새 버전 파일을 찾지 못했어요") }
            } catch (e: Exception) {
                runOnUiThread { toast("업데이트 확인에 실패했어요. 인터넷 연결을 확인해 주세요") }
            }
        }.start()
    }

    private fun downloadAndInstall() {
        val dlg = AlertDialog.Builder(this)
            .setTitle("업데이트")
            .setMessage("내려받는 중… 0%")
            .setCancelable(false)
            .create()
        dlg.show()
        Thread {
            try {
                val c = openHttp("$UPDATE_BASE/app-debug.apk?t=${System.currentTimeMillis()}")
                val total = c.contentLengthLong
                val installer = packageManager.packageInstaller
                val params = android.content.pm.PackageInstaller.SessionParams(
                    android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL
                )
                val session = installer.openSession(installer.createSession(params))
                c.inputStream.use { input ->
                    session.openWrite("cleanview.apk", 0, if (total > 0) total else -1).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    runOnUiThread { dlg.setMessage("내려받는 중… $pct%") }
                                }
                            }
                        }
                        session.fsync(out)
                    }
                }
                val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
                val pi = android.app.PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java).setAction(ACTION_INSTALL_STATUS), flags
                )
                session.commit(pi.intentSender)
                session.close()
                runOnUiThread { if (!isFinishing) dlg.dismiss() }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing) dlg.dismiss()
                    toast("업데이트를 내려받지 못했어요")
                }
            }
        }.start()
    }

    /** 설치 진행 상태: 시스템 설치 확인 화면을 띄우거나 실패를 알림 */
    private fun onInstallStatus(i: Intent) {
        val status = i.getIntExtra(
            android.content.pm.PackageInstaller.EXTRA_STATUS,
            android.content.pm.PackageInstaller.STATUS_FAILURE
        )
        when (status) {
            android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) try {
                    startActivity(confirm)
                } catch (_: Exception) {
                    toast("설치 화면을 열지 못했어요")
                }
            }
            android.content.pm.PackageInstaller.STATUS_SUCCESS -> toast("업데이트했어요")
            android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED -> toast("업데이트를 취소했어요")
            else -> toast(
                "업데이트 설치에 실패했어요: " +
                    (i.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE) ?: status)
            )
        }
    }

    // ───────────────────────── 영상 다운로드 ─────────────────────────

    private val longPressCheck = Runnable { checkVideoAt(lastX, lastY, false) }
    private var downX = 0f
    private var downY = 0f
    private val webLoc = IntArray(2)

    /** 터치는 그대로 WebView에 전달하고, 여기서는 관찰만 함 (WebView 터치 처리에 끼어들지 않음) */
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
        try {
            watchVideoGesture(e)
        } catch (_: Exception) {
        }
        return super.dispatchTouchEvent(e)
    }

    /** 영상을 길게 누르거나 두 손가락으로 누르면 다운로드 여부를 물어봄 */
    private fun watchVideoGesture(e: android.view.MotionEvent) {
        val slop = 24 * resources.displayMetrics.density
        web.getLocationOnScreen(webLoc)
        val offX = e.rawX - e.x - webLoc[0]
        val offY = e.rawY - e.y - webLoc[1]
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                handler.removeCallbacks(longPressCheck)
                twoValid = false
                val x = e.x + offX
                val y = e.y + offY
                val inside = x >= 0 && y >= 0 && x <= web.width && y <= web.height
                if (inside && !hideMode && !homeVisible && customView == null) {
                    lastX = x; lastY = y; downX = x; downY = y
                    handler.postDelayed(longPressCheck, 600)
                }
            }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                handler.removeCallbacks(longPressCheck)
                twoValid = e.pointerCount == 2 && !hideMode && !homeVisible && customView == null
                if (twoValid) {
                    twoStart[0] = e.getX(0) + offX; twoStart[1] = e.getY(0) + offY
                    twoStart[2] = e.getX(1) + offX; twoStart[3] = e.getY(1) + offY
                }
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1) {
                    if (Math.abs(e.x + offX - downX) > slop || Math.abs(e.y + offY - downY) > slop) {
                        handler.removeCallbacks(longPressCheck)
                    }
                } else if (twoValid && e.pointerCount == 2) {
                    // 손가락이 움직이면 확대/축소 동작이므로 취소
                    for (i in 0..1) {
                        if (Math.abs(e.getX(i) + offX - twoStart[i * 2]) > slop ||
                            Math.abs(e.getY(i) + offY - twoStart[i * 2 + 1]) > slop
                        ) twoValid = false
                    }
                }
            }
            android.view.MotionEvent.ACTION_POINTER_UP -> {
                if (twoValid && e.pointerCount == 2) {
                    twoValid = false
                    checkVideoAt((twoStart[0] + twoStart[2]) / 2, (twoStart[1] + twoStart[3]) / 2, true)
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressCheck)
                twoValid = false
            }
        }
    }

    private fun checkVideoAt(x: Float, y: Float, twoFinger: Boolean) {
        if (hideMode || homeVisible) return
        web.evaluateJavascript("$jsVideo($x,$y,${web.width},$twoFinger)") { res ->
            val o = try { JSONObject(res) } catch (_: Exception) { null }
            val detected = synchronized(mediaUrls) { mediaUrls.lastOrNull() }
            when (o?.optString("t")) {
                "url" -> {
                    val u = o.optString("u")
                    val lower = u.substringBefore('?').lowercase()
                    if (!isHttp(u) || lower.endsWith(".m3u8") || lower.endsWith(".mpd")) {
                        toast("스트리밍 방식 영상이라 저장할 수 없어요")
                    } else confirmVideoDownload(u)
                }
                // 다른 출처 iframe 안의 영상은 직접 못 읽으므로, 페이지가 불러온 영상 파일 주소를 사용
                "iframe", "none" ->
                    if (detected != null) confirmVideoDownload(detected)
                    else if (twoFinger) toast("저장할 수 있는 영상을 찾지 못했어요")
                "blob" -> toast("스트리밍 방식 영상이라 저장할 수 없어요")
                else -> if (twoFinger) toast("저장할 수 있는 영상을 찾지 못했어요")
            }
        }
    }

    private fun confirmVideoDownload(url: String) {
        val ext = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        val mime = when (ext) {
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            else -> "video/mp4"
        }
        AlertDialog.Builder(this)
            .setTitle("영상 다운로드")
            .setMessage(url)
            .setPositiveButton("다운로드") { _, _ ->
                startDownload(url, web.settings.userAgentString, null, mime)
            }
            .setNegativeButton("취소", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_FILE) {
            fileCallback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            )
            fileCallback = null
        } else {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    private fun startDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        if (!isHttp(url)) {
            toast("이 형식의 다운로드는 지원하지 않아요")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 2)
            toast("저장 권한을 허용한 뒤 다시 받아주세요")
            return
        }
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                if (!userAgent.isNullOrEmpty()) addRequestHeader("User-Agent", userAgent)
                web.url?.let { addRequestHeader("Referer", it) }
                if (!mimeType.isNullOrEmpty()) setMimeType(mimeType)
                setTitle(name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            }
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            toast("다운로드를 시작했어요: $name")
        } catch (e: Exception) {
            toast("다운로드에 실패했어요")
        }
    }

    // ───────────────────────── 도메인 판별 ─────────────────────────

    /** intent:// 주소에서 크롬이 대신 여는 웹 주소(browser_fallback_url 또는 http 주소)를 꺼냄 */
    private fun intentFallback(url: String): String? = try {
        val i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
        val fb = i.getStringExtra("browser_fallback_url")
        val data = i.data?.toString()
        when {
            fb != null && isHttp(fb) -> fb
            data != null && isHttp(data) -> data
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun isHttp(url: String) = url.startsWith("http://") || url.startsWith("https://")

    private fun sameSite(a: String?, b: String?): Boolean {
        val ha = try { Uri.parse(a ?: return false).host } catch (_: Exception) { null } ?: return false
        val hb = try { Uri.parse(b ?: return false).host } catch (_: Exception) { null } ?: return false
        return baseDomain(ha) == baseDomain(hb)
    }

    companion object {
        private const val HOME = "https://www.google.com"
        private const val KEY_LAST_URL = "last_url"
        private const val KEY_FAVS = "favorites"
        private const val KEY_ADBLOCK = "adblock"
        private const val REQ_FILE = 1
        private const val ACTION_INSTALL_STATUS = "com.personal.cleanview.INSTALL_STATUS"

        /** 앱 내 업데이트가 받아오는 위치 (저장소 main 브랜치) */
        private const val UPDATE_BASE =
            "https://raw.githubusercontent.com/ARKDIO/claude/main/CleanView"

        private val VIDEO_EXT = listOf(".mp4", ".webm", ".m4v", ".mov")

        private val SECOND_LEVEL = setOf(
            "co", "or", "ne", "go", "ac", "re", "pe", "com", "net", "org", "edu", "gov", "mil",
            "es", "ms", "hs", "kg", "sc"
        )

        /** 기본 도메인: example.com, example.co.kr 처럼 2단계 도메인 고려 */
        fun baseDomain(host: String): String {
            val h = host.lowercase().trimEnd('.')
            if (h.contains(':') || Regex("^[0-9.]+$").matches(h)) return h // IP
            val p = h.split('.')
            if (p.size <= 2) return h
            val tld = p[p.size - 1]
            val sld = p[p.size - 2]
            val n = if (tld.length == 2 && sld in SECOND_LEVEL) 3 else 2
            return p.takeLast(n).joinToString(".")
        }

        private val AD_HOSTS = listOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "adservice.google.co.kr", "2mdn.net", "googletagservices.com",
            "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "mgid.com", "revcontent.com",
            "popads.net", "popcash.net", "propellerads.com", "propellerclick.com",
            "adsterra.com", "adsterratools.com", "exoclick.com", "exosrv.com", "exdynsrv.com",
            "juicyads.com", "trafficjunky.net", "clickadu.com", "hilltopads.net", "onclickads.net",
            "adnxs.com", "amazon-adsystem.com", "adsrvr.org", "pubmatic.com", "rubiconproject.com",
            "openx.net", "smartadserver.com", "adform.net", "moatads.com", "media.net",
            "mobon.net", "dable.io", "realclick.co.kr", "adop.cc", "cauly.co.kr", "cauly.net",
            "adcr.naver.com", "widerplanet.com", "tenping.kr", "adpopcorn.com", "igaworks.com",
            "adpies.com", "adinc.kr", "linkprice.com", "interworksmedia.co.kr", "ads-twitter.com",
            "display.ad.daum.net", "adfit.kakao.com", "admixer.co.kr", "nasmedia.co.kr"
        )

        fun isAdHost(host: String): Boolean =
            AD_HOSTS.any { host == it || host.endsWith(".$it") }

        private fun emptyResponse() =
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }
}
