package com.personal.toptap

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import kotlin.math.abs

/**
 * 화면 맨 위(상태바)에 보이지 않는 터치 영역을 띄우고,
 * 그곳을 누르면 지금 보고 있는 화면을 맨 위로 스크롤하는 접근성 서비스.
 */
class TopTapService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var strip: Strip? = null
    private var stripParams: WindowManager.LayoutParams? = null

    /** 상태바가 보이는 중인지 (영상·게임 전체화면이면 false) */
    private var statusBarVisible = true

    /** 새로 누르면 진행 중이던 스크롤을 멈추기 위한 번호 */
    private var scrollToken = 0

    override fun onServiceConnected() {
        running = true
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(this)
        attach()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 터치 영역이 떨어져 있으면 다시 붙임
        if (strip == null && ::prefs.isInitialized) attach()
    }
    override fun onInterrupt() = Unit

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key != Prefs.SPEED && key != Prefs.ADAPTIVE) attach()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        attach()
    }

    override fun onDestroy() {
        running = false
        stripInfo = "서비스가 꺼졌어요"
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        detach()
        super.onDestroy()
    }

    // ───────────────────────── 터치 영역 ─────────────────────────

    private fun detach() {
        strip?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        strip = null
        stripParams = null
    }

    /** 설정에 맞춰 터치 영역을 다시 붙임 */
    private fun attach() {
        detach()
        if (!prefs.getBoolean(Prefs.ENABLED, true)) {
            stripInfo = "앱에서 \"사용\"이 꺼져 있어요"
            return
        }
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (landscape && prefs.getBoolean(Prefs.OFF_IN_LANDSCAPE, true)) {
            stripInfo = "가로 화면이라 꺼져 있어요"
            return
        }

        val dm = resources.displayMetrics
        val region = prefs.getString(Prefs.REGION, Prefs.REGION_RIGHT)
        val width = if (region == Prefs.REGION_FULL) WindowManager.LayoutParams.MATCH_PARENT
        else (dm.widthPixels * 0.4f).toInt()

        val lp = WindowManager.LayoutParams(
            width, statusBarHeight(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or when (region) {
            Prefs.REGION_LEFT -> Gravity.START
            Prefs.REGION_RIGHT -> Gravity.END
            else -> Gravity.CENTER_HORIZONTAL
        }
        lp.x = 0
        lp.y = 0
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // 상태바 자리까지 밀려나지 않고 화면 맨 위에 그대로 붙게 함
            lp.fitInsetsTypes = 0
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        statusBarVisible = true
        touchInfo = "켜짐"
        val v = Strip(this)
        v.setBackgroundColor(
            if (prefs.getBoolean(Prefs.SHOW_AREA, false)) Color.argb(110, 255, 59, 48) else Color.TRANSPARENT
        )
        try {
            wm.addView(v, lp)
            strip = v
            stripParams = lp
            stripInfo = "터치 영역을 붙였어요 (위치 확인 중)"
            v.post {
                val loc = IntArray(2)
                v.getLocationOnScreen(loc)
                stripInfo = "터치 영역: 왼쪽 ${loc[0]}, 위 ${loc[1]}, 가로 ${v.width}, 세로 ${v.height}" +
                    " / 화면 ${dm.widthPixels}x${dm.heightPixels}"
            }
        } catch (e: Throwable) {
            stripInfo = "터치 영역을 붙이지 못했어요: ${e.javaClass.simpleName} ${e.message ?: ""}"
        }
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) resources.getDimensionPixelSize(id) else 0
        return maxOf(h, (24 * resources.displayMetrics.density).toInt())
    }

    /** 전체화면(상태바 숨김)일 때는 터치를 가로채지 않게 함 */
    private fun setStatusBarVisible(visible: Boolean) {
        if (statusBarVisible == visible) return
        statusBarVisible = visible
        val v = strip ?: return
        val lp = stripParams ?: return
        val off = !visible && prefs.getBoolean(Prefs.OFF_IN_FULLSCREEN, false)
        touchInfo = (if (off) "꺼짐" else "켜짐") + " (상태바 보임 판정: " + (if (visible) "예" else "아니오") + ")"
        lp.flags = if (off) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        try { wm.updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    private inner class Strip(ctx: Context) : View(ctx) {
        private val slop = 22 * resources.displayMetrics.density
        private var downX = 0f
        private var downY = 0f
        private var downAt = 0L
        private var swiped = false
        private var lastTapAt = 0L

        init {
            if (Build.VERSION.SDK_INT >= 30) {
                setOnApplyWindowInsetsListener { _, insets ->
                    setStatusBarVisible(insets.isVisible(WindowInsets.Type.statusBars()))
                    insets
                }
            } else {
                @Suppress("DEPRECATION")
                setOnSystemUiVisibilityChangeListener { flags ->
                    setStatusBarVisible(flags and SYSTEM_UI_FLAG_FULLSCREEN == 0)
                }
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touches++
                    downX = e.rawX; downY = e.rawY; downAt = e.eventTime; swiped = false
                }
                MotionEvent.ACTION_MOVE -> {
                    // 아래로 쓸어내리면 원래대로 알림창을 열어 줌
                    if (!swiped && e.rawY - downY > slop) {
                        swiped = true
                        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val still = abs(e.rawX - downX) < slop && abs(e.rawY - downY) < slop
                    if (!swiped && still && e.eventTime - downAt < 500) onTap(e.eventTime)
                }
            }
            return true
        }

        private fun onTap(now: Long) {
            taps++
            if (prefs.getBoolean(Prefs.DOUBLE_TAP, false)) {
                if (now - lastTapAt > 350) {
                    lastTapAt = now
                    return
                }
                lastTapAt = 0
            }
            if (prefs.getBoolean(Prefs.HAPTIC, true)) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            scrollToTop()
        }
    }

    // ───────────────────────── 맨 위로 스크롤 ─────────────────────────

    private fun scrollToTop() {
        val token = ++scrollToken
        val root = try { rootInActiveWindow } catch (_: Exception) { null }
        val node = root?.let { findScrollable(it) }
        if (node == null) {
            lastScroll = if (root == null) "화면 정보를 읽지 못해 쓸어내리기로 대신함" else "스크롤 영역을 못 찾아 쓸어내리기로 대신함"
            flingDown(token, 3)
            return
        }
        lastScroll = "스크롤 영역 찾음: ${node.className}"
        val action = if (node.actionList.contains(AccessibilityAction.ACTION_SCROLL_UP))
            AccessibilityAction.ACTION_SCROLL_UP.id
        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD

        // 전체 속도(1~5)와, 멀리 내려갔을수록 빨라지는 옵션
        val speed = SPEED_FACTORS[prefs.getInt(Prefs.SPEED, 3).coerceIn(1, 5) - 1]
        val adaptive = prefs.getBoolean(Prefs.ADAPTIVE, true)
        var count = 0
        val step = object : Runnable {
            override fun run() {
                if (token != scrollToken) return
                val moved = try { node.performAction(action) } catch (_: Exception) { false }
                count++
                // 더 못 올라가면(맨 위) 끝. 아주 긴 화면에서도 멈추도록 횟수 제한
                if (moved && count < 400) handler.postDelayed(this, stepDelay(count, speed, adaptive))
            }
        }
        step.run()
    }

    /**
     * 한 화면씩 올리는 동작 사이의 쉬는 시간(ms).
     * 조금만 내려간 화면은 처음 몇 번이 천천히 이어져 부드럽게 올라가고,
     * 많이 내려간 화면은 횟수가 쌓일수록 간격이 줄어 빠르게 올라감.
     */
    private fun stepDelay(count: Int, speed: Float, adaptive: Boolean): Long {
        val base = if (adaptive) {
            // 170ms에서 시작해 한 번마다 22%씩 줄어 14ms까지
            maxOf(14.0, 170.0 * Math.pow(0.78, (count - 1).toDouble()))
        } else 60.0
        return maxOf(4.0, base / speed).toLong()
    }

    companion object {
        /** 전체 속도 1(느리게)~5(아주 빠르게)의 배수 */
        private val SPEED_FACTORS = floatArrayOf(0.45f, 0.7f, 1f, 1.6f, 2.6f)

        /** 설정 화면에 보여줄 현재 상태 */
        @Volatile var running = false
        @Volatile var stripInfo = "아직 시작하지 않았어요"
        @Volatile var taps = 0
        @Volatile var touchInfo = "-"
        @Volatile var touches = 0
        @Volatile var lastScroll = "-"
    }

    /** 화면에서 가장 큰 "세로로 스크롤되는" 영역 찾기 */
    private fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val rect = Rect()
        var visited = 0
        while (queue.isNotEmpty() && visited < 4000) {
            val n = queue.removeFirst()
            visited++
            if (n.isScrollable && n.isVisibleToUser && scrollsVertically(n)) {
                n.getBoundsInScreen(rect)
                val area = rect.width().toLong() * rect.height().toLong()
                if (area > bestArea) {
                    bestArea = area
                    best = n
                }
            }
            for (i in 0 until n.childCount) {
                val c = try { n.getChild(i) } catch (_: Exception) { null }
                if (c != null) queue.add(c)
            }
        }
        return best
    }

    private fun scrollsVertically(n: AccessibilityNodeInfo): Boolean {
        val actions = n.actionList
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_UP) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN)
        ) return true
        // 좌우로만 넘기는 영역(탭 페이지, 가로 목록)은 제외
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_LEFT) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_RIGHT)
        ) return false
        val cls = n.className?.toString() ?: ""
        if (cls.contains("ViewPager") || cls.contains("HorizontalScrollView") || cls.contains("Gallery")) return false
        return actions.contains(AccessibilityAction.ACTION_SCROLL_BACKWARD) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_FORWARD)
    }

    /** 스크롤 영역을 못 찾은 화면(게임 엔진으로 만든 앱 등)에서는 빠르게 쓸어내리는 동작으로 대신함 */
    private fun flingDown(token: Int, times: Int) {
        if (times <= 0 || token != scrollToken) return
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, dm.heightPixels * 0.30f)
            lineTo(x, dm.heightPixels * 0.88f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) {
                    handler.postDelayed({ flingDown(token, times - 1) }, 120)
                }
            }, null)
        } catch (_: Exception) {
        }
    }
}
