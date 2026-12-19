package com.personal.toptap

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** 설정 이름 모음 (서비스와 설정 화면이 같이 씀) */
object Prefs {
    const val NAME = "toptap"
    const val ENABLED = "enabled"
    const val REGION = "region"
    const val REGION_FULL = "full"
    const val REGION_RIGHT = "right"
    const val REGION_LEFT = "left"
    const val DOUBLE_TAP = "double_tap"
    const val HAPTIC = "haptic"
    const val SHOW_AREA = "show_area"
    const val OFF_IN_LANDSCAPE = "off_in_landscape"
    const val SPEED = "speed"
    const val ADAPTIVE = "adaptive_speed"
    const val OFF_IN_FULLSCREEN = "off_in_fullscreen_v2"
}

/** 설정 화면. 한 번 켜두면 어느 앱에서든 동작하고, 폰을 껐다 켜도 유지됨 */
class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var status: TextView
    private lateinit var openSettings: Button
    private lateinit var diag: TextView
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            ticker.postDelayed(this, 1000)
        }
    }
    private val d by lazy { resources.displayMetrics.density }
    private fun px(v: Int) = (v * d).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(28), px(20), px(32))
        }

        col.addView(text("맨위로", 26f, Color.WHITE, bold = true))
        col.addView(text("화면 맨 위(상태바)를 누르면 지금 보는 화면이 맨 위로 올라가요.", 14f, GRAY).pad(top = 6))

        // 켜짐 상태 카드
        status = text("", 15f, Color.WHITE, bold = true)
        openSettings = Button(this).apply {
            text = "접근성 설정 열기"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        col.addView(card().apply {
            addView(status)
            addView(
                text(
                    "접근성 설정 → 설치된 앱 → \"맨위로\" 를 켜주세요. 한 번 켜두면 계속 유지돼요.\n\n" +
                        "켜기 버튼이 회색으로 막혀 있으면: 설정 → 애플리케이션 → 맨위로 → 오른쪽 위 ⋮ → \"제한된 설정 허용\" 을 먼저 눌러주세요.",
                    13f, GRAY
                ).pad(top = 8, bottom = 10)
            )
            addView(openSettings)
        }.margin(top = 18))

        // 설정 카드
        // 속도 카드
        val speedNames = arrayOf("느리게", "조금 느리게", "보통", "빠르게", "아주 빠르게")
        val speedLabel = text("", 13f, GRAY)
        fun showSpeed(v: Int) { speedLabel.text = "전체 속도: " + speedNames[v - 1] }
        showSpeed(prefs.getInt(Prefs.SPEED, 3).coerceIn(1, 5))
        col.addView(card().apply {
            addView(text("올라가는 속도", 15f, Color.WHITE, bold = true))
            addView(speedLabel.pad(top = 10, bottom = 2))
            addView(android.widget.SeekBar(this@MainActivity).apply {
                max = 4
                progress = prefs.getInt(Prefs.SPEED, 3).coerceIn(1, 5) - 1
                setPadding(px(12), px(10), px(12), px(10))
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: android.widget.SeekBar?, value: Int, fromUser: Boolean) {
                        showSpeed(value + 1)
                        prefs.edit().putInt(Prefs.SPEED, value + 1).apply()
                    }
                    override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: android.widget.SeekBar?) = Unit
                })
            })
            addView(switch("내려간 만큼 속도 조절", Prefs.ADAPTIVE, true))
            addView(text("조금 내려갔을 땐 부드럽게, 많이 내려갔을 땐 점점 빠르게 올라가요. 끄면 처음부터 끝까지 같은 속도예요.", 12f, GRAY))
        }.margin(top = 14))

        col.addView(card().apply {
            addView(switch("사용", Prefs.ENABLED, true))
            addView(label("누르는 위치"))
            addView(RadioGroup(this@MainActivity).apply {
                val current = prefs.getString(Prefs.REGION, Prefs.REGION_RIGHT)
                listOf(
                    Prefs.REGION_RIGHT to "오른쪽 (배터리 표시 근처)",
                    Prefs.REGION_LEFT to "왼쪽 (시계 근처)",
                    Prefs.REGION_FULL to "맨 윗줄 전체"
                ).forEachIndexed { i, (value, name) ->
                    addView(RadioButton(this@MainActivity).apply {
                        id = i + 1
                        text = name
                        textSize = 15f
                        setTextColor(Color.WHITE)
                        isChecked = value == current
                        setOnClickListener { prefs.edit().putString(Prefs.REGION, value).apply() }
                    })
                }
            })
            addView(switch("두 번 눌러야 동작 (실수 방지)", Prefs.DOUBLE_TAP, false).margin(top = 8))
            addView(switch("누를 때 진동", Prefs.HAPTIC, true))
            addView(switch("가로 화면에서는 끄기", Prefs.OFF_IN_LANDSCAPE, true))
            addView(switch("전체화면(영상·게임)에서는 끄기 (시험 기능)", Prefs.OFF_IN_FULLSCREEN, false))
            addView(switch("누르는 영역을 빨갛게 보이기 (위치 확인용)", Prefs.SHOW_AREA, false))
        }.margin(top = 14))

        // 지금 상태 (문제가 있을 때 이 부분을 찍어 보내면 원인을 알 수 있음)
        diag = text("", 12f, GRAY)
        col.addView(card().apply {
            addView(text("지금 상태", 13f, Color.WHITE, bold = true))
            addView(diag.pad(top = 6))
        }.margin(top = 14))

        col.addView(
            text(
                "· 상태바를 아래로 쓸어내리면 평소처럼 알림창이 열려요.\n" +
                    "· 화면 내용을 저장하거나 밖으로 보내지 않아요.",
                13f, GRAY
            ).pad(top = 16)
        )

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        ticker.post(tick)
    }

    override fun onPause() {
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    private fun refresh() {
        diag.text = "버전 1.4\n" +
            "접근성 스위치: " + (if (isServiceOn()) "켜짐" else "꺼짐") + "\n" +
            "서비스 실행: " + (if (TopTapService.running) "실행 중" else "실행 안 됨") + "\n" +
            TopTapService.stripInfo + "\n" +
            "터치 받기: " + TopTapService.touchInfo + "\n" +
            "손이 닿은 횟수: " + TopTapService.touches + " / 눌린 횟수: " + TopTapService.taps + "\n" +
            "마지막 동작: " + TopTapService.lastScroll
        val on = isServiceOn()
        status.text = if (on) "● 켜져 있어요" else "○ 아직 꺼져 있어요"
        status.setTextColor(if (on) Color.rgb(60, 210, 120) else Color.rgb(255, 150, 60))
    }

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, TopTapService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    // ───────────────────────── 화면 조각 ─────────────────────────

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(0f, 1.25f)
    }

    private fun label(s: String) = text(s, 13f, GRAY).pad(top = 14, bottom = 2)

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), px(16), px(16), px(16))
        background = GradientDrawable().apply {
            setColor(Color.rgb(24, 24, 26))
            cornerRadius = 16 * d
        }
    }

    private fun switch(name: String, key: String, default: Boolean) = Switch(this).apply {
        text = name
        textSize = 15f
        setTextColor(Color.WHITE)
        isChecked = prefs.getBoolean(key, default)
        setPadding(0, px(10), 0, px(10))
        setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
    }

    private fun <T : View> T.pad(top: Int = 0, bottom: Int = 0): T {
        setPadding(paddingLeft, px(top), paddingRight, px(bottom))
        return this
    }

    private fun <T : View> T.margin(top: Int): T {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = px(top) }
        return this
    }

    private companion object {
        val GRAY = Color.rgb(150, 150, 155)
    }
}
