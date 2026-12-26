package com.arkdio.scrolltop

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 접었을 때는 화면 상단의 보이지 않는 터치 영역을, 펼쳤을 때는 반투명 화살표 버튼을 띄우고
 * 누르면 [TopScroller]로 화면을 맨 위로 올립니다.
 */
class ScrollTopService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private var scroller: TopScroller? = null
    private var connected = false

    private var topView: View? = null
    private var topParams: WindowManager.LayoutParams? = null
    private var btnView: ArrowButtonView? = null
    private var btnParams: WindowManager.LayoutParams? = null
    private var draggingButton = false

    private var foregroundPkg: String? = null
    private var imeVisible = false

    private val updateRunnable = Runnable { updateOverlays() }
    private val stateRunnable = Runnable {
        refreshWindowState()
        updateOverlays()
    }
    private val fadeRunnable = Runnable {
        btnView?.animate()?.alpha(baseAlpha() * 0.4f)?.setDuration(400)?.start()
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = scheduleUpdate()
        override fun onDisplayRemoved(displayId: Int) = scheduleUpdate()
        override fun onDisplayChanged(displayId: Int) = scheduleUpdate()
    }

    /** 화면이 꺼지거나 잠금이 풀릴 때 다시 판단해서, 잠금 화면에서는 아무것도 띄우지 않습니다. */
    private val lockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scroller?.cancel()
            main.removeCallbacks(updateRunnable)
            main.post(updateRunnable)
        }
    }

    private fun isLocked(): Boolean =
        (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs.get(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
        (getSystemService(DISPLAY_SERVICE) as DisplayManager).registerDisplayListener(displayListener, main)
        val lockFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(lockReceiver, lockFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(lockReceiver, lockFilter)
        }
        scroller = TopScroller(this)
        connected = true
        updateOverlays()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        main.removeCallbacks(stateRunnable)
        main.postDelayed(stateRunnable, 120)
    }

    override fun onInterrupt() {
        scroller?.cancel()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        scheduleUpdate()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (draggingButton) return
        main.removeCallbacks(updateRunnable)
        main.post(updateRunnable)
    }

    override fun onDestroy() {
        if (connected) {
            connected = false
            main.removeCallbacksAndMessages(null)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            (getSystemService(DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(displayListener)
            try {
                unregisterReceiver(lockReceiver)
            } catch (e: Exception) {
                // 등록되지 않은 경우
            }
            removeTop()
            removeButton()
            scroller?.destroy()
            scroller = null
        }
        super.onDestroy()
    }

    private fun scheduleUpdate() {
        main.removeCallbacks(updateRunnable)
        // 접거나 펼친 직후에는 화면 정보가 바뀌는 데 잠깐 걸려서 조금 기다렸다가 반영합니다.
        main.postDelayed(updateRunnable, 250)
    }

    private fun refreshWindowState() {
        try {
            imeVisible = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            val pkg = rootInActiveWindow?.packageName?.toString()
            if (pkg != null && pkg != packageName) foregroundPkg = pkg
        } catch (e: Exception) {
            // 창 정보를 못 읽으면 이전 상태를 유지합니다.
        }
    }

    // ---- 어떤 것을 보여 줄지 결정 ----

    private fun updateOverlays() {
        if (!connected) return
        val config = resources.configuration
        val unfolded = config.smallestScreenWidthDp >= Prefs.UNFOLDED_MIN_DP
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

        val excluded = prefs.getStringSet(Prefs.EXCLUDED, emptySet()) ?: emptySet()
        val enabled = prefs.getBoolean(Prefs.ENABLED, true) && foregroundPkg !in excluded && !isLocked()

        val showTop = enabled && when (prefs.getInt(Prefs.TOP_MODE, 0)) {
            0 -> !unfolded
            1 -> true
            else -> false
        }
        val showButton = enabled && when (prefs.getInt(Prefs.BTN_MODE, 0)) {
            0 -> unfolded
            1 -> true
            else -> false
        } && (!landscape || prefs.getBoolean(Prefs.BTN_LANDSCAPE, false)) &&
            !(imeVisible && prefs.getBoolean(Prefs.BTN_HIDE_IME, true))

        try {
            if (showTop) showTop() else removeTop()
            if (showButton) showButton() else removeButton()
        } catch (e: Exception) {
            // 창을 붙이지 못하는 순간(화면 전환 중 등)에는 다음 갱신 때 다시 시도합니다.
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun overlayParams(width: Int, height: Int): WindowManager.LayoutParams {
        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        return params
    }

    private fun trigger(view: View) {
        // 잠금 화면에서는 어떤 동작도 대신 수행하지 않습니다.
        if (isLocked()) {
            updateOverlays()
            return
        }
        if (prefs.getBoolean(Prefs.HAPTIC, true)) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        scroller?.toggle(
            prefs.getInt(Prefs.METHOD, TopScroller.METHOD_AUTO),
            prefs.getInt(Prefs.SWIPE_COUNT, Prefs.DEF_SWIPE_COUNT)
        )
    }

    // ---- 상단 터치 영역 ----

    private fun statusBarHeight(): Int {
        val insets = wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
        )
        return if (insets.top > 0) insets.top else dp(24)
    }

    private fun showTop() {
        val screenWidth = wm.currentWindowMetrics.bounds.width()
        val width = (screenWidth * prefs.getInt(Prefs.TOP_WIDTH, Prefs.DEF_TOP_WIDTH) / 100f)
            .roundToInt().coerceAtLeast(dp(40))
        val height = (statusBarHeight() * prefs.getInt(Prefs.TOP_HEIGHT, Prefs.DEF_TOP_HEIGHT) / 100f)
            .roundToInt().coerceAtLeast(dp(8))
        val gravity = Gravity.TOP or when (prefs.getInt(Prefs.TOP_ALIGN, Prefs.DEF_TOP_ALIGN)) {
            0 -> Gravity.LEFT
            2 -> Gravity.RIGHT
            else -> Gravity.CENTER_HORIZONTAL
        }
        val color = if (prefs.getBoolean(Prefs.TOP_SHOW_AREA, false)) 0x551A73E8 else 0

        val existing = topView
        val params = topParams
        if (existing != null && params != null) {
            existing.setBackgroundColor(color)
            if (params.width != width || params.height != height || params.gravity != gravity) {
                params.width = width
                params.height = height
                params.gravity = gravity
                wm.updateViewLayout(existing, params)
            }
            return
        }

        val view = View(this)
        view.setBackgroundColor(color)
        attachTopTouch(view)
        val newParams = overlayParams(width, height)
        newParams.gravity = gravity
        wm.addView(view, newParams)
        topView = view
        topParams = newParams
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTopTouch(view: View) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var moved = false
        var panelAction = 0
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    moved = false
                    panelAction = 0
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    // 아래로 쓸어내린 것은 알림창을 열려는 동작이므로 대신 열어 줍니다.
                    // 비스듬히 시작해도 놓치지 않도록 손가락을 뗄 때까지 계속 확인합니다.
                    if (panelAction == 0 && dy > slop && dy > abs(dx) * 0.5f &&
                        prefs.getBoolean(Prefs.TOP_SWIPE_PANEL, true)
                    ) {
                        panelAction = panelActionFor(downX)
                        performGlobalAction(panelAction)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (panelAction != 0) {
                        // 손가락이 닿아 있는 동안의 요청은 가끔 무시되므로 뗀 뒤에 한 번 더 엽니다.
                        // (이미 열려 있으면 아무 변화가 없습니다.)
                        val action = panelAction
                        main.postDelayed({ if (connected && !isLocked()) performGlobalAction(action) }, 120)
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && !moved &&
                        e.eventTime - e.downTime < 500
                    ) {
                        trigger(v)
                    }
                }
            }
            true
        }
    }

    /** 삼성 기본 설정처럼 오른쪽에서 내리면 빠른 설정, 그 외에는 알림창을 엽니다. */
    private fun panelActionFor(x: Float): Int {
        val screenWidth = wm.currentWindowMetrics.bounds.width()
        return if (x > screenWidth * 0.66f) GLOBAL_ACTION_QUICK_SETTINGS else GLOBAL_ACTION_NOTIFICATIONS
    }

    private fun removeTop() {
        topView?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                // 이미 떼어진 경우
            }
        }
        topView = null
        topParams = null
    }

    // ---- 화살표 버튼 ----

    private fun baseAlpha(): Float =
        prefs.getInt(Prefs.BTN_OPACITY, Prefs.DEF_BTN_OPACITY).coerceIn(10, 100) / 100f

    private fun showButton() {
        val size = dp(prefs.getInt(Prefs.BTN_SIZE, Prefs.DEF_BTN_SIZE))
        val bounds = wm.currentWindowMetrics.bounds
        val maxX = (bounds.width() - size).coerceAtLeast(0)
        val maxY = (bounds.height() - size).coerceAtLeast(0)
        val x = (prefs.getFloat(Prefs.BTN_X, Prefs.DEF_BTN_X).coerceIn(0f, 1f) * maxX).roundToInt()
        val y = (prefs.getFloat(Prefs.BTN_Y, Prefs.DEF_BTN_Y).coerceIn(0f, 1f) * maxY).roundToInt()

        var view = btnView
        var params = btnParams
        if (view == null || params == null) {
            view = ArrowButtonView(this)
            attachButtonTouch(view)
            params = overlayParams(size, size)
            params.gravity = Gravity.TOP or Gravity.LEFT
            params.x = x
            params.y = y
            wm.addView(view, params)
            btnView = view
            btnParams = params
        } else if (params.width != size || params.x != x || params.y != y) {
            params.width = size
            params.height = size
            params.x = x
            params.y = y
            wm.updateViewLayout(view, params)
        }
        view.iconStyle = prefs.getInt(Prefs.BTN_ICON, 0)
        view.colorStyle = prefs.getInt(Prefs.BTN_COLOR, 0)
        wakeButton()
    }

    /** 버튼을 설정한 투명도로 되돌리고, 자동 흐려짐이 켜져 있으면 잠시 뒤 더 흐리게 합니다. */
    private fun wakeButton() {
        val view = btnView ?: return
        main.removeCallbacks(fadeRunnable)
        view.animate().cancel()
        view.alpha = baseAlpha()
        if (prefs.getBoolean(Prefs.BTN_FADE, false)) main.postDelayed(fadeRunnable, 3000)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachButtonTouch(view: View) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { v, e ->
            val params = btnParams ?: return@setOnTouchListener true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                    draggingButton = false
                    main.removeCallbacks(fadeRunnable)
                    v.animate().cancel()
                    v.alpha = baseAlpha()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!draggingButton && !prefs.getBoolean(Prefs.BTN_LOCK, false) &&
                        (abs(dx) > slop || abs(dy) > slop)
                    ) {
                        draggingButton = true
                    }
                    if (draggingButton) {
                        val bounds = wm.currentWindowMetrics.bounds
                        params.x = (startX + dx).roundToInt()
                            .coerceIn(0, (bounds.width() - params.width).coerceAtLeast(0))
                        params.y = (startY + dy).roundToInt()
                            .coerceIn(0, (bounds.height() - params.height).coerceAtLeast(0))
                        wm.updateViewLayout(v, params)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (draggingButton) {
                        val bounds = wm.currentWindowMetrics.bounds
                        val maxX = (bounds.width() - params.width).coerceAtLeast(1)
                        val maxY = (bounds.height() - params.height).coerceAtLeast(1)
                        prefs.edit()
                            .putFloat(Prefs.BTN_X, params.x.toFloat() / maxX)
                            .putFloat(Prefs.BTN_Y, params.y.toFloat() / maxY)
                            .apply()
                        // 저장이 끝난 뒤에 설정 변경 알림을 다시 받도록 합니다.
                        main.post { draggingButton = false }
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        trigger(v)
                    }
                    wakeButton()
                }
            }
            true
        }
    }

    private fun removeButton() {
        main.removeCallbacks(fadeRunnable)
        btnView?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
                // 이미 떼어진 경우
            }
        }
        btnView = null
        btnParams = null
    }
}
