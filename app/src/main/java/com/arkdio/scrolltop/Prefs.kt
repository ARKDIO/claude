package com.arkdio.scrolltop

import android.content.Context
import android.content.SharedPreferences

/** 설정 값의 이름과 기본값을 한곳에 모아 둡니다. */
object Prefs {
    const val FILE = "settings"

    const val ENABLED = "enabled"

    // 상단 터치 (커버 화면)
    const val TOP_MODE = "top_mode"            // 0 접었을 때만, 1 항상, 2 끄기
    const val TOP_HEIGHT = "top_height_pct"    // 상태바 높이 대비 %
    const val TOP_WIDTH = "top_width_pct"      // 화면 너비 대비 %
    const val TOP_ALIGN = "top_align"          // 0 왼쪽, 1 가운데, 2 오른쪽
    const val TOP_SWIPE_PANEL = "top_swipe_panel"
    const val TOP_SHOW_AREA = "top_show_area"

    // 화살표 버튼 (펼친 화면)
    const val BTN_MODE = "btn_mode"            // 0 펼쳤을 때만, 1 항상, 2 끄기
    const val BTN_LANDSCAPE = "btn_landscape"
    const val BTN_OPACITY = "btn_opacity"      // 10..100 %
    const val BTN_SIZE = "btn_size"            // dp
    const val BTN_ICON = "btn_icon"            // 0..4
    const val BTN_COLOR = "btn_color"          // 0 어둡게, 1 밝게, 2 파랑
    const val BTN_X = "btn_x"                  // 0..1
    const val BTN_Y = "btn_y"                  // 0..1
    const val BTN_LOCK = "btn_lock"
    const val BTN_FADE = "btn_fade"
    const val BTN_HIDE_IME = "btn_hide_ime"

    // 공통
    const val HAPTIC = "haptic"
    const val METHOD = "method"                // 0 자동, 1 안전, 2 스와이프만
    const val SWIPE_COUNT = "swipe_count"
    const val EXCLUDED = "excluded"

    const val DEF_TOP_HEIGHT = 100
    // 오른쪽 위 구석은 비워 두어 빠른 설정(볼륨·밝기) 패널을 원래대로 쓸 수 있게 합니다.
    const val DEF_TOP_WIDTH = 65
    const val DEF_TOP_ALIGN = 0
    const val DEF_BTN_OPACITY = 50
    const val DEF_BTN_SIZE = 52
    const val DEF_BTN_X = 0.94f
    const val DEF_BTN_Y = 0.84f
    const val DEF_SWIPE_COUNT = 3

    /** 이 dp 이상이면 펼친 화면(큰 화면)으로 봅니다. */
    const val UNFOLDED_MIN_DP = 600

    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
