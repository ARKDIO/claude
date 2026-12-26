package com.arkdio.scrolltop

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** 설정 화면. 값은 바로 저장되고, 켜져 있는 서비스가 즉시 반영합니다. */
class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var excludedSummary: TextView
    private var preview: ArrowButtonView? = null
    private val iconViews = ArrayList<ArrowButtonView>()
    private val refreshers = ArrayList<() -> Unit>()

    private var accent = Color.BLUE
    private var secondary = Color.GRAY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        accent = attrColor(android.R.attr.colorAccent)
        secondary = attrColor(android.R.attr.textColorSecondary)

        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(20), dp(20), dp(20), dp(48))
        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        // 다른 앱이 화면을 가린 상태에서는 터치를 받지 않습니다(터치 가로채기 방지).
        scroll.filterTouchesWhenObscured = true
        scroll.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        setContentView(scroll)

        buildUi()
        prefs.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        refreshAll()
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        refreshAll()
    }

    private fun refreshAll() {
        for (refresher in refreshers) refresher()
    }

    // ---- 화면 구성 ----

    private fun buildUi() {
        val title = text("맨 위로", 28f, bold = true)
        content.addView(title)
        content.addView(text("상단 터치나 화살표 버튼으로 화면을 맨 위로 올려요.", 14f, color = secondary))

        // 서비스 상태
        statusText = text("", 15f, bold = true)
        statusText.setPadding(0, dp(20), 0, dp(4))
        content.addView(statusText)
        content.addView(
            text(
                "처음 켤 때: ① 아래 '앱 정보 열기' → 오른쪽 위 ⋮ → '제한된 설정 허용' " +
                    "② '접근성 설정 열기' → 설치된 앱 → '맨 위로' 켜기",
                13f, color = secondary
            )
        )
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(0, dp(8), 0, 0)
        buttons.addView(button("접근성 설정 열기") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        buttons.addView(button("앱 정보 열기") {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        content.addView(buttons)

        switchRow("기능 사용", "끄면 터치 영역과 버튼이 모두 사라져요.", Prefs.ENABLED, true)

        // 상단 터치
        section("상단 터치 (접었을 때)")
        choiceRow("사용할 때", Prefs.TOP_MODE, arrayOf("접었을 때만", "항상", "사용 안 함"), 0)
        sliderRow("터치 영역 높이", Prefs.TOP_HEIGHT, 50, 250, Prefs.DEF_TOP_HEIGHT) { "상태바의 $it%" }
        sliderRow("터치 영역 너비", Prefs.TOP_WIDTH, 20, 100, Prefs.DEF_TOP_WIDTH) { "화면의 $it%" }
        choiceRow("터치 영역 위치", Prefs.TOP_ALIGN, arrayOf("왼쪽", "가운데", "오른쪽"), Prefs.DEF_TOP_ALIGN)
        content.addView(
            text(
                "기본값은 오른쪽 위 구석을 비워 둬요. 그쪽에서 쓸어내리면 볼륨·밝기 패널이 원래대로 내려와요.",
                13f, color = secondary
            )
        )
        switchRow(
            "아래로 쓸면 알림창 열기",
            "터치 영역에서 아래로 쓸어내리면 알림창(오른쪽은 빠른 설정)을 열어요.",
            Prefs.TOP_SWIPE_PANEL, true
        )
        switchRow("터치 영역 표시", "영역을 파랗게 보여 줘요. 크기를 맞출 때 켜 보세요.", Prefs.TOP_SHOW_AREA, false)

        // 화살표 버튼
        section("화살표 버튼 (펼쳤을 때)")
        choiceRow("사용할 때", Prefs.BTN_MODE, arrayOf("펼쳤을 때만", "항상", "사용 안 함"), 0)
        switchRow("가로 모드에서도 표시", "꺼 두면 세로로 볼 때만 나와요.", Prefs.BTN_LANDSCAPE, false)
        addPreview()
        addIconPicker()
        choiceRow("버튼 색상", Prefs.BTN_COLOR, arrayOf("어둡게", "밝게", "파랑"), 0)
        sliderRow("투명도", Prefs.BTN_OPACITY, 10, 100, Prefs.DEF_BTN_OPACITY) { "$it% 보임" }
        sliderRow("크기", Prefs.BTN_SIZE, 36, 96, Prefs.DEF_BTN_SIZE) { "${it}dp" }
        positionRow("가로 위치", Prefs.BTN_X, Prefs.DEF_BTN_X, "왼쪽", "오른쪽")
        positionRow("세로 위치", Prefs.BTN_Y, Prefs.DEF_BTN_Y, "위", "아래")
        content.addView(
            text("버튼을 손가락으로 끌어서 옮겨도 돼요. 옮긴 위치는 자동으로 저장돼요.", 13f, color = secondary)
        )
        actionRow("위치 빠르게 고르기", "우측 하단, 좌측 하단 등") { showPositionPresets() }
        switchRow("위치 잠금", "끌어도 움직이지 않게 해요.", Prefs.BTN_LOCK, false)
        switchRow("자동 흐려짐", "3초 동안 안 쓰면 더 투명해져요.", Prefs.BTN_FADE, false)
        switchRow("키보드가 뜨면 숨기기", null, Prefs.BTN_HIDE_IME, true)

        // 공통
        section("공통")
        switchRow("진동 피드백", null, Prefs.HAPTIC, true)
        choiceRow(
            "스크롤 방식", Prefs.METHOD,
            arrayOf("자동 (권장)", "안전 (스크롤 정보가 있는 앱만)", "쓸어 올리기만"), 0
        )
        sliderRow("쓸어 올리기 횟수", Prefs.SWIPE_COUNT, 1, 10, Prefs.DEF_SWIPE_COUNT) { "${it}번" }
        content.addView(
            text(
                "'자동'은 스크롤 영역을 찾아 맨 위까지 올리고, 찾지 못하는 앱에서만 쓸어 올리기를 써요. " +
                    "올라가는 중에 다시 누르면 멈춰요.",
                13f, color = secondary
            )
        )
        excludedSummary = actionRow("사용하지 않을 앱", "") {
            startActivity(Intent(this, AppListActivity::class.java))
        }
        refreshers.add {
            val count = prefs.getStringSet(Prefs.EXCLUDED, emptySet())?.size ?: 0
            excludedSummary.text = if (count == 0) "선택한 앱 없음" else "${count}개 앱에서 꺼짐"
        }
    }

    private fun refreshStatus() {
        if (isServiceEnabled()) {
            statusText.text = "● 접근성 서비스가 켜져 있어요"
            statusText.setTextColor(0xFF1E8E3E.toInt())
        } else {
            statusText.text = "● 접근성 서비스가 꺼져 있어요"
            statusText.setTextColor(0xFFD93025.toInt())
        }
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, ScrollTopService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    // ---- 버튼 미리보기 / 아이콘 선택 ----

    private fun addPreview() {
        val box = FrameLayout(this)
        val background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFF9AA0A6.toInt(), 0xFF202124.toInt())
        )
        background.cornerRadius = dp(16).toFloat()
        box.background = background
        val view = ArrowButtonView(this)
        box.addView(view, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
        preview = view
        val params = LinearLayout.LayoutParams(MATCH, dp(130))
        params.topMargin = dp(12)
        content.addView(box, params)
        content.addView(text("미리보기 (밝은 배경 ↔ 어두운 배경)", 12f, color = secondary))

        refreshers.add {
            val size = dp(prefs.getInt(Prefs.BTN_SIZE, Prefs.DEF_BTN_SIZE))
            val lp = view.layoutParams
            if (lp.width != size) {
                lp.width = size
                lp.height = size
                view.layoutParams = lp
            }
            view.iconStyle = prefs.getInt(Prefs.BTN_ICON, 0)
            view.colorStyle = prefs.getInt(Prefs.BTN_COLOR, 0)
            view.alpha = prefs.getInt(Prefs.BTN_OPACITY, Prefs.DEF_BTN_OPACITY) / 100f
        }
    }

    private fun addIconPicker() {
        content.addView(rowTitle("아이콘 모양"))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(4), 0, dp(8))
        for (i in 0 until ArrowButtonView.ICON_COUNT) {
            val view = ArrowButtonView(this)
            view.iconStyle = i
            view.setOnClickListener { prefs.edit().putInt(Prefs.BTN_ICON, i).apply() }
            val params = LinearLayout.LayoutParams(dp(48), dp(48))
            params.marginEnd = dp(12)
            row.addView(view, params)
            iconViews.add(view)
        }
        content.addView(row)
        refreshers.add {
            val selected = prefs.getInt(Prefs.BTN_ICON, 0)
            val color = prefs.getInt(Prefs.BTN_COLOR, 0)
            for ((index, view) in iconViews.withIndex()) {
                view.colorStyle = color
                view.alpha = if (index == selected) 1f else 0.35f
                val scale = if (index == selected) 1.1f else 0.9f
                view.scaleX = scale
                view.scaleY = scale
            }
        }
    }

    private fun showPositionPresets() {
        val names = arrayOf("우측 하단 (기본)", "좌측 하단", "우측 중앙", "좌측 중앙", "우측 상단", "좌측 상단")
        val xs = floatArrayOf(Prefs.DEF_BTN_X, 0.06f, Prefs.DEF_BTN_X, 0.06f, Prefs.DEF_BTN_X, 0.06f)
        val ys = floatArrayOf(Prefs.DEF_BTN_Y, Prefs.DEF_BTN_Y, 0.5f, 0.5f, 0.14f, 0.14f)
        AlertDialog.Builder(this)
            .setTitle("버튼 위치")
            .setItems(names) { _, which ->
                prefs.edit().putFloat(Prefs.BTN_X, xs[which]).putFloat(Prefs.BTN_Y, ys[which]).apply()
            }
            .show()
    }

    // ---- 행 만들기 ----

    private fun section(title: String) {
        val view = text(title, 14f, bold = true, color = accent)
        view.setPadding(0, dp(32), 0, dp(4))
        content.addView(view)
    }

    private fun rowTitle(title: String): TextView {
        val view = text(title, 16f)
        view.setPadding(0, dp(14), 0, 0)
        return view
    }

    private fun switchRow(title: String, summary: String?, key: String, default: Boolean) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(12), 0, dp(4))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.addView(text(title, 16f))
        if (summary != null) texts.addView(text(summary, 13f, color = secondary))
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))

        val switch = Switch(this)
        switch.isChecked = prefs.getBoolean(key, default)
        switch.setOnCheckedChangeListener { _, checked ->
            if (prefs.getBoolean(key, default) != checked) prefs.edit().putBoolean(key, checked).apply()
        }
        row.addView(switch)
        row.setOnClickListener { switch.toggle() }
        content.addView(row)
        refreshers.add {
            val value = prefs.getBoolean(key, default)
            if (switch.isChecked != value) switch.isChecked = value
        }
    }

    private fun sliderRow(
        title: String, key: String, min: Int, max: Int, default: Int, format: (Int) -> String
    ) {
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.setPadding(0, dp(14), 0, 0)
        header.addView(text(title, 16f), LinearLayout.LayoutParams(0, WRAP, 1f))
        val value = text("", 14f, color = secondary)
        header.addView(value)
        content.addView(header)

        val bar = SeekBar(this)
        bar.min = min
        bar.max = max
        bar.progress = prefs.getInt(key, default)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) prefs.edit().putInt(key, progress).apply()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        content.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        refreshers.add {
            val current = prefs.getInt(key, default)
            if (bar.progress != current) bar.progress = current
            value.text = format(current)
        }
    }

    /** 0~1 사이 값으로 저장하는 위치용 슬라이더. */
    private fun positionRow(title: String, key: String, default: Float, startLabel: String, endLabel: String) {
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.setPadding(0, dp(14), 0, 0)
        header.addView(text(title, 16f), LinearLayout.LayoutParams(0, WRAP, 1f))
        val value = text("", 14f, color = secondary)
        header.addView(value)
        content.addView(header)

        val bar = SeekBar(this)
        bar.min = 0
        bar.max = 100
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) prefs.edit().putFloat(key, progress / 100f).apply()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        content.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        refreshers.add {
            val current = (prefs.getFloat(key, default).coerceIn(0f, 1f) * 100).roundToInt()
            if (bar.progress != current) bar.progress = current
            value.text = "$startLabel ← $current% → $endLabel"
        }
    }

    private fun choiceRow(title: String, key: String, options: Array<String>, default: Int) {
        val summary = actionRow(title, "") {
            val current = prefs.getInt(key, default)
            AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(options, current) { dialog, which ->
                    prefs.edit().putInt(key, which).apply()
                    dialog.dismiss()
                }
                .show()
        }
        refreshers.add {
            summary.text = options[prefs.getInt(key, default).coerceIn(0, options.size - 1)]
        }
    }

    /** 누르면 동작하는 행. 요약 글자를 바꿀 수 있도록 TextView를 돌려줍니다. */
    private fun actionRow(title: String, summary: String, onClick: () -> Unit): TextView {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, dp(12), 0, dp(4))
        row.addView(text(title, 16f))
        val summaryView = text(summary, 13f, color = accent)
        row.addView(summaryView)
        row.setOnClickListener { onClick() }
        content.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        return summaryView
    }

    private fun button(label: String, onClick: () -> Unit): Button {
        val button = Button(this)
        button.text = label
        button.isAllCaps = false
        button.setOnClickListener { onClick() }
        return button
    }

    private fun text(value: String, sizeSp: Float, bold: Boolean = false, color: Int? = null): TextView {
        val view = TextView(this)
        view.text = value
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (bold) view.setTypeface(view.typeface, Typeface.BOLD)
        if (color != null) view.setTextColor(color)
        return view
    }

    private fun attrColor(attr: Int): Int {
        val array = obtainStyledAttributes(intArrayOf(attr))
        val color = array.getColor(0, Color.GRAY)
        array.recycle()
        return color
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
