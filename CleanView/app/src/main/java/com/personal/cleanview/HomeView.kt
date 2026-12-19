package com.personal.cleanview

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** 홈 화면: 내가 지정한 주소들을 썸네일 그리드로 보여주는 갤러리 */
class HomeView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private class Item(val id: String, var title: String, var url: String, var autoTitle: Boolean)

    /** 썸네일을 눌렀을 때 열 주소를 넘겨줌 */
    var onOpen: ((String) -> Unit)? = null

    /** 썸네일을 받아올 때 쓸 User-Agent (브라우저와 동일하게) */
    var userAgent: String = ""

    private val prefs = context.getSharedPreferences("home", Context.MODE_PRIVATE)
    private val items = ArrayList<Item>()
    private val thumbs = HashMap<String, Bitmap?>()
    private val main = Handler(Looper.getMainLooper())
    private val dp = resources.displayMetrics.density
    private val thumbDir = File(context.filesDir, "thumbs")

    private val grid = GridView(context)
    private val colsButton = TextView(context)
    private var columns = prefs.getInt("columns", 3).coerceIn(1, 6)

    private fun px(v: Int) = (v * dp).toInt()

    // ───────────────────────── 화면 구성 ─────────────────────────

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tile = (convertView as? Tile) ?: Tile(context)
            val item = items[position]
            val bmp = thumbOf(item.id)
            tile.image.setImageBitmap(bmp)
            tile.letter.visibility = if (bmp == null) View.VISIBLE else View.GONE
            tile.letter.text = (hostOf(item.url).firstOrNull() ?: '?').uppercase()
            tile.label.text = item.title
            tile.label.textSize = if (columns <= 3) 13f else 11f
            return tile
        }
    }

    private inner class Tile(ctx: Context) : LinearLayout(ctx) {
        val image = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val letter = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(150, 150, 155))
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
        }
        val label = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(px(2), px(6), px(2), px(4))
        }

        init {
            orientation = VERTICAL
            val frame = RatioFrame(ctx).apply {
                setBackgroundColor(Color.rgb(28, 28, 30))
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, 12 * dp)
                    }
                }
                addView(image, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                addView(letter, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
            addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    /** 가로 16 : 세로 10 비율을 유지하는 썸네일 틀 */
    private class RatioFrame(ctx: Context) : FrameLayout(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            super.onMeasure(
                widthMeasureSpec, MeasureSpec.makeMeasureSpec(w * 10 / 16, MeasureSpec.EXACTLY)
            )
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true // 뒤에 있는 웹 화면으로 터치가 새지 않게

        fun barButton(v: TextView, label: String, size: Float) = v.apply {
            text = label
            textSize = size
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minWidth = px(48)
            setPadding(px(10), 0, px(10), 0)
            val tv = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
            setBackgroundResource(tv.resourceId)
        }

        val plus = barButton(TextView(context), "+", 28f)
        plus.contentDescription = "주소 추가"
        plus.setOnClickListener { askAdd() }
        barButton(colsButton, "${columns}칸", 14f)
        colsButton.setOnClickListener { askColumns() }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), 0, px(4), 0)
            addView(TextView(context).apply {
                text = "홈"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(colsButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(44)))
            addView(plus, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, px(44)))
        }

        val empty = TextView(context).apply {
            text = "오른쪽 위 + 를 눌러\n자주 가는 사이트를 추가해 보세요"
            setTextColor(Color.rgb(130, 130, 135))
            textSize = 14f
            gravity = Gravity.CENTER
        }

        grid.apply {
            numColumns = columns
            horizontalSpacing = px(10)
            verticalSpacing = px(8)
            setPadding(px(12), px(6), px(12), px(24))
            clipToPadding = false
            setSelector(android.R.color.transparent)
            adapter = this@HomeView.adapter
            emptyView = empty
            setOnItemClickListener { _, _, pos, _ -> onOpen?.invoke(items[pos].url) }
            setOnItemLongClickListener { _, _, pos, _ -> askEdit(items[pos]); true }
        }

        val body = FrameLayout(context).apply {
            addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            isClickable = true // 뒤에 숨겨 둔 썸네일용 화면으로 터치가 새지 않게
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(48)))
            addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        load()
    }

    // ───────────────────────── 저장 ─────────────────────────

    private fun load() {
        items.clear()
        try {
            val arr = JSONArray(prefs.getString("items", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items.add(Item(o.getString("id"), o.optString("title"), o.getString("url"), o.optBoolean("auto")))
            }
        } catch (_: Exception) {
        }
        adapter.notifyDataSetChanged()
    }

    private fun save() {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url).put("auto", it.autoTitle))
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    private fun thumbFile(id: String) = File(thumbDir, "$id.jpg")

    private fun thumbOf(id: String): Bitmap? {
        if (thumbs.containsKey(id)) return thumbs[id]
        val f = thumbFile(id)
        val bmp = if (f.exists()) try { BitmapFactory.decodeFile(f.path) } catch (_: Throwable) { null } else null
        thumbs[id] = bmp
        return bmp
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    private fun hostOf(url: String): String =
        (try { Uri.parse(url).host } catch (_: Exception) { null } ?: url).removePrefix("www.")

    // ───────────────────────── 추가 / 수정 ─────────────────────────

    /** 칸 수 고르기 (메뉴에서도 부를 수 있음) */
    fun askColumns() {
        val choices = arrayOf("1칸", "2칸", "3칸", "4칸", "5칸", "6칸")
        AlertDialog.Builder(context)
            .setTitle("홈 화면 칸 수")
            .setSingleChoiceItems(choices, columns - 1) { dlg, which ->
                columns = which + 1
                prefs.edit().putInt("columns", columns).apply()
                grid.numColumns = columns
                colsButton.text = "${columns}칸"
                adapter.notifyDataSetChanged()
                dlg.dismiss()
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun field(hintText: String, value: String = "") = EditText(context).apply {
        setText(value)
        hint = hintText
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(Color.rgb(120, 120, 120))
    }

    private fun askAdd() {
        val urlField = field("주소 (예: naver.com)").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        val nameField = field("이름 (비워두면 자동)")
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(22), px(8), px(22), 0)
            addView(urlField)
            addView(nameField)
        }
        val dlg = AlertDialog.Builder(context)
            .setTitle("홈에 주소 추가")
            .setView(box)
            .setPositiveButton("추가") { _, _ ->
                val url = normalize(urlField.text.toString())
                if (url == null) {
                    toast("주소를 정확히 입력해 주세요")
                } else {
                    val name = nameField.text.toString().trim()
                    val item = Item(
                        System.currentTimeMillis().toString(36),
                        name.ifEmpty { hostOf(url) }, url, name.isEmpty()
                    )
                    items.add(item)
                    save()
                    adapter.notifyDataSetChanged()
                    fetch(item)
                }
            }
            .setNegativeButton("취소", null)
            .create()
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        urlField.requestFocus()
    }

    private fun askEdit(item: Item) {
        AlertDialog.Builder(context)
            .setTitle(item.title)
            .setItems(arrayOf("이름 바꾸기", "주소 바꾸기", "썸네일 다시 받기", "삭제")) { _, which ->
                when (which) {
                    0 -> askText("이름 바꾸기", item.title) {
                        item.title = it
                        item.autoTitle = false
                        save()
                        adapter.notifyDataSetChanged()
                    }
                    1 -> askText("주소 바꾸기", item.url) {
                        val url = normalize(it)
                        if (url == null) toast("주소를 정확히 입력해 주세요")
                        else {
                            item.url = url
                            save()
                            fetch(item)
                        }
                    }
                    2 -> {
                        toast("썸네일을 다시 받는 중이에요")
                        fetch(item)
                    }
                    3 -> {
                        items.remove(item)
                        thumbs.remove(item.id)
                        thumbFile(item.id).delete()
                        save()
                        adapter.notifyDataSetChanged()
                    }
                }
            }
            .show()
    }

    private fun askText(title: String, value: String, onDone: (String) -> Unit) {
        val input = field("", value).apply { selectAll() }
        val box = FrameLayout(context).apply {
            setPadding(px(22), px(8), px(22), 0)
            addView(input)
        }
        val dlg = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("저장") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) onDone(t)
            }
            .setNegativeButton("취소", null)
            .create()
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        input.requestFocus()
    }

    private fun normalize(input: String): String? {
        val t = input.trim()
        if (t.isEmpty() || t.contains(' ')) return null
        val url = if (Regex("^https?://.+", RegexOption.IGNORE_CASE).matches(t)) t else "https://$t"
        val host = try { Uri.parse(url).host } catch (_: Exception) { null }
        return if (host.isNullOrEmpty() || !host.contains('.') && host != "localhost") null else url
    }

    // ───────────────────────── 썸네일 받아오기 ─────────────────────────

    /** 숨은 브라우저 화면이 페이지에서 읽어 보내는 결과를 받는 통로 */
    private class ThumbBridge(val onDone: (String) -> Unit) {
        @android.webkit.JavascriptInterface
        fun done(json: String) = onDone(json)
    }

    /**
     * 그 페이지를 숨은 브라우저 화면으로 실제로 열어서, 그 페이지의 대표 이미지(og:image)와 제목을 읽어 썸네일로 저장.
     * 순서: 페이지 안에서 직접 받은 og:image → 앱이 내려받은 og:image → 페이지 화면 캡처 → 사이트 아이콘
     */
    @android.annotation.SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun fetch(item: Item) {
        val pageUrl = item.url
        val probe = android.webkit.WebView(context)
        var finished = false
        var asked = false

        fun finish(json: String) {
            if (finished) return
            finished = true
            val shot = capture(probe)
            removeView(probe)
            probe.stopLoading()
            probe.destroy()
            val o = try { JSONObject(json) } catch (_: Exception) { JSONObject() }
            val img = o.optString("img")
            val icon = o.optString("icon")
            val data = o.optString("data")
            val title = o.optString("title")
            Thread {
                var bmp: Bitmap? = null
                try {
                    if (data.isNotEmpty()) bmp = decode(android.util.Base64.decode(data, android.util.Base64.DEFAULT))
                } catch (_: Throwable) {
                }
                if (bmp == null && img.isNotEmpty()) bmp = try { download(img, pageUrl) } catch (_: Throwable) { null }
                if (bmp == null && shot != null) bmp = shot
                if (bmp == null) {
                    for (u in listOfNotNull(icon.ifEmpty { null }, resolve(pageUrl, "/favicon.ico"))) {
                        bmp = try { download(u, pageUrl) } catch (_: Throwable) { null }
                        if (bmp != null) break
                    }
                }
                val result = bmp
                if (result != null) {
                    try {
                        thumbDir.mkdirs()
                        FileOutputStream(thumbFile(item.id)).use { result.compress(Bitmap.CompressFormat.JPEG, 86, it) }
                    } catch (_: Throwable) {
                    }
                }
                main.post {
                    if (item !in items || item.url != pageUrl) return@post
                    if (result != null) thumbs[item.id] = result
                    if (item.autoTitle && title.isNotBlank()) item.title = title.trim()
                    save()
                    adapter.notifyDataSetChanged()
                }
            }.start()
        }

        fun ask() {
            if (asked || finished) return
            asked = true
            probe.evaluateJavascript(THUMB_JS, null)
            main.postDelayed({ finish("{}") }, 9000) // 페이지가 답을 못 보내는 경우
        }

        probe.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            javaScriptCanOpenWindowsAutomatically = false
            loadWithOverviewMode = true
            useWideViewPort = true
            if (userAgent.isNotEmpty()) userAgentString = userAgent
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(probe, true)
        probe.addJavascriptInterface(ThumbBridge { json -> main.post { finish(json) } }, "__cvThumb")
        probe.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: android.webkit.WebView, request: android.webkit.WebResourceRequest
            ): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https" // 앱 실행 링크 등은 무시
            }

            override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                // 대표 이미지 정보를 나중에 채워 넣는 사이트가 있어 잠깐 기다렸다 읽음
                main.postDelayed({ ask() }, 1500)
            }
        }
        // 화면에는 안 보이게 홈 화면 맨 뒤(검은 바탕 아래)에 붙여 둠
        addView(probe, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        main.postDelayed({ ask() }, 20000) // 로딩이 끝나지 않는 페이지
        probe.loadUrl(pageUrl)
    }

    /** 숨은 화면에 그려진 페이지 윗부분을 캡처 (빈 화면이면 null) */
    private fun capture(view: View): Bitmap? = try {
        val w = view.width
        if (w <= 0 || view.height <= 0) null else {
            val bmp = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val scale = 640f / w
            canvas.scale(scale, scale)
            view.draw(canvas)
            // 한 가지 색뿐이면 아직 아무것도 안 그려진 것
            val first = bmp.getPixel(20, 20)
            var same = true
            for (x in 1..7) for (y in 1..5) if (bmp.getPixel(x * 80, y * 66) != first) same = false
            if (same) null else bmp
        }
    } catch (_: Throwable) {
        null
    }

    private fun open(start: String, accept: String, referer: String? = null): HttpURLConnection {
        var u = start
        repeat(6) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 12000
            c.readTimeout = 15000
            if (userAgent.isNotEmpty()) c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
            if (referer != null) c.setRequestProperty("Referer", referer)
            try {
                CookieManager.getInstance().getCookie(u)?.let { c.setRequestProperty("Cookie", it) }
            } catch (_: Throwable) {
            }
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("redirect without location")
                c.disconnect()
                u = URL(URL(u), loc).toString()
            } else {
                if (code >= 400) throw IOException("HTTP $code")
                return c
            }
        }
        throw IOException("too many redirects")
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun resolve(base: String, ref: String): String? = try {
        val u = URL(URL(base), ref).toString()
        if (u.startsWith("http://") || u.startsWith("https://")) u else null
    } catch (_: Exception) {
        null
    }

    private fun download(url: String, referer: String): Bitmap? {
        val conn = open(url, "image/avif,image/webp,image/*,*/*;q=0.8", referer)
        return decode(conn.inputStream.use { readLimited(it, 6 * 1024 * 1024) })
    }

    /** 이미지를 썸네일 크기(640x400)로 맞춤. 작은 아이콘은 어두운 바탕 가운데에 놓음 */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 640) sample *= 2
        val src = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val w = 640
        val h = 400
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(28, 28, 30))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (src.width < 300 || src.height < 180) {
            // 아이콘: 확대해서 뭉개지지 않게 가운데에 적당한 크기로
            val scale = minOf(3f, 200f / maxOf(src.width, src.height).toFloat()).coerceAtLeast(1f)
            val dw = (src.width * scale).toInt()
            val dh = (src.height * scale).toInt()
            canvas.drawBitmap(src, null, Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), paint)
        } else {
            // 사진: 틀에 꽉 차게 가운데를 잘라 넣음
            val scale = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
            val cw = (w / scale).toInt()
            val ch = (h / scale).toInt()
            val cx = (src.width - cw) / 2
            val cy = (src.height - ch) / 2
            canvas.drawBitmap(src, Rect(cx, cy, cx + cw, cy + ch), Rect(0, 0, w, h), paint)
        }
        return out
    }

    private companion object {
        /** 페이지 안에서 실행: 그 페이지의 og:image·제목을 읽고, 가능하면 이미지까지 직접 받아서 넘김 */
        const val THUMB_JS = """(function(){
  function m(k){var e=document.querySelector('meta[property="'+k+'"],meta[name="'+k+'"]');return e?(e.getAttribute('content')||''):'';}
  var a=document.createElement('a');
  function abs(u){if(!u)return '';a.href=u;return a.href;}
  var img=abs(m('og:image:secure_url')||m('og:image')||m('og:image:url')||m('twitter:image')||m('twitter:image:src'));
  var ic=document.querySelector('link[rel~="apple-touch-icon"],link[rel~="icon"]');
  var out={img:img,icon:ic?abs(ic.getAttribute('href')):'',title:m('og:title')||document.title||''};
  var sent=false;
  function send(){if(sent)return;sent=true;__cvThumb.done(JSON.stringify(out));}
  if(!img){send();return;}
  setTimeout(send,6000);
  fetch(img,{credentials:'include'}).then(function(r){if(!r.ok)throw 0;return r.blob();}).then(function(b){
    if(b.size>4000000)throw 0;
    var fr=new FileReader();
    fr.onload=function(){out.data=String(fr.result).split(',')[1]||'';send();};
    fr.onerror=send;
    fr.readAsDataURL(b);
  }).catch(send);
})()"""
    }
}
