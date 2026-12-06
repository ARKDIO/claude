package com.arkdio.scrolltop

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo

/**
 * 지금 보이는 화면을 맨 위로 올립니다.
 *
 * 1) 화면에서 세로로 스크롤되는 영역을 찾아 "위로 스크롤" 동작을 끝까지 반복합니다.
 *    이미 맨 위면 아무것도 하지 않아서 당겨서 새로고침이 실수로 실행되지 않습니다.
 * 2) 스크롤 정보를 알려 주지 않는 앱에서는 위로 빠르게 쓸어 올리는 제스처를 대신 보냅니다.
 */
class TopScroller(private val service: AccessibilityService) {

    private val thread = HandlerThread("scroll-top").apply { start() }
    private val worker = Handler(thread.looper)

    @Volatile
    private var running = false

    @Volatile
    private var generation = 0

    /** 실행 중에 다시 누르면 멈춥니다. */
    fun toggle(method: Int, swipeCount: Int) {
        if (running) {
            cancel()
            return
        }
        running = true
        val gen = ++generation
        worker.post { start(gen, method, swipeCount) }
    }

    fun cancel() {
        generation++
        running = false
    }

    fun destroy() {
        cancel()
        thread.quitSafely()
    }

    private fun finish(gen: Int) {
        if (gen == generation) running = false
    }

    private fun start(gen: Int, method: Int, swipeCount: Int) {
        try {
            if (method == METHOD_SWIPE_ONLY) {
                swipe(gen, swipeCount)
                return
            }
            val found = findTargets()
            when {
                found.scrollableUp != null -> runActions(gen, found.scrollableUp)
                found.anyVertical -> finish(gen) // 이미 맨 위
                method == METHOD_AUTO -> swipe(gen, swipeCount)
                else -> finish(gen)
            }
        } catch (e: Exception) {
            finish(gen)
        }
    }

    // ---- 스크롤 동작 방식 ----

    private fun runActions(gen: Int, first: AccessibilityNodeInfo) {
        val startedAt = SystemClock.uptimeMillis()
        var node: AccessibilityNodeInfo? = first
        var steps = 0

        // 목록이 지원하면 첫 줄로 바로 이동합니다.
        try {
            if (first.actionList.contains(AccessibilityAction.ACTION_SCROLL_TO_POSITION)) {
                val args = Bundle()
                args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, 0)
                args.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_COLUMN_INT, 0)
                first.performAction(AccessibilityAction.ACTION_SCROLL_TO_POSITION.id, args)
            }
        } catch (e: Exception) {
            // 지원하지 않으면 아래 반복 스크롤로 진행합니다.
        }

        val step = object : Runnable {
            override fun run() {
                if (gen != generation) return
                try {
                    val elapsed = SystemClock.uptimeMillis() - startedAt
                    if (steps >= MAX_STEPS || elapsed > MAX_DURATION_MS) {
                        finish(gen)
                        return
                    }
                    var current = node
                    if (current == null || !current.refresh() || !canScrollUp(current)) {
                        // 안쪽 목록이 끝났으면 바깥쪽에 더 올릴 영역이 있는지 다시 찾습니다.
                        current = findTargets().scrollableUp
                        node = current
                    }
                    if (current == null || !performUp(current)) {
                        finish(gen)
                        return
                    }
                    steps++
                    worker.postDelayed(this, STEP_INTERVAL_MS)
                } catch (e: Exception) {
                    finish(gen)
                }
            }
        }
        worker.postDelayed(step, 60)
    }

    private fun canScrollUp(node: AccessibilityNodeInfo): Boolean {
        val actions = node.actionList
        return actions.contains(AccessibilityAction.ACTION_SCROLL_UP) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    private fun performUp(node: AccessibilityNodeInfo): Boolean {
        val actions = node.actionList
        return when {
            actions.contains(AccessibilityAction.ACTION_SCROLL_UP) ->
                node.performAction(AccessibilityAction.ACTION_SCROLL_UP.id)
            actions.contains(AccessibilityAction.ACTION_SCROLL_BACKWARD) ->
                node.performAction(AccessibilityAction.ACTION_SCROLL_BACKWARD.id)
            else -> false
        }
    }

    // ---- 스크롤 영역 찾기 ----

    private class Found(val scrollableUp: AccessibilityNodeInfo?, val anyVertical: Boolean)

    private fun roots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        try {
            service.rootInActiveWindow?.let { result.add(it) }
        } catch (e: Exception) {
            // 무시
        }
        try {
            val windows = service.windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { (if (it.isActive) 2 else 0) + (if (it.isFocused) 1 else 0) }
            for (w in windows) {
                val root = w.root ?: continue
                if (result.none { it == root }) result.add(root)
            }
        } catch (e: Exception) {
            // 무시
        }
        return result.filter { it.packageName?.toString() != service.packageName }
    }

    private fun findTargets(): Found {
        var anyVertical = false
        for (root in roots()) {
            val found = findIn(root)
            if (found.scrollableUp != null) return found
            if (found.anyVertical) anyVertical = true
        }
        return Found(null, anyVertical)
    }

    private fun findIn(root: AccessibilityNodeInfo): Found {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        var anyVertical = false
        val bounds = Rect()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue

            if (node.isScrollable) {
                node.getBoundsInScreen(bounds)
                val area = bounds.width().toLong() * bounds.height().toLong()
                if (bounds.height() >= MIN_HEIGHT_PX && area > 0 && !isHorizontal(node, bounds)) {
                    anyVertical = true
                    if (canScrollUp(node) && area > bestArea) {
                        best = node
                        bestArea = area
                    }
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = try {
                    node.getChild(i)
                } catch (e: Exception) {
                    null
                }
                if (child != null) queue.add(child)
            }
        }
        return Found(best, anyVertical)
    }

    /** 좌우로 넘기는 영역(페이지, 가로 목록)은 건드리지 않도록 걸러냅니다. */
    private fun isHorizontal(node: AccessibilityNodeInfo, bounds: Rect): Boolean {
        val actions = node.actionList
        val vertical = actions.contains(AccessibilityAction.ACTION_SCROLL_UP) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN)
        if (vertical) return false
        val horizontal = actions.contains(AccessibilityAction.ACTION_SCROLL_LEFT) ||
            actions.contains(AccessibilityAction.ACTION_SCROLL_RIGHT)
        if (horizontal) return true

        val className = node.className?.toString() ?: ""
        if (className.contains("ViewPager") || className.contains("HorizontalScrollView")) return true

        val info = node.collectionInfo
        if (info != null && info.rowCount <= 1 && info.columnCount > 1) return true

        return bounds.width() > bounds.height() * 3
    }

    // ---- 쓸어 올리기 방식 ----

    private fun swipe(gen: Int, remaining: Int) {
        if (gen != generation || remaining <= 0) {
            finish(gen)
            return
        }
        val area = Rect()
        try {
            service.rootInActiveWindow?.getBoundsInScreen(area)
        } catch (e: Exception) {
            // 아래에서 전체 화면 크기로 대체합니다.
        }
        if (area.width() <= 0 || area.height() <= 0) {
            val wm = service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
            area.set(wm.currentWindowMetrics.bounds)
        }
        val x = area.exactCenterX()
        val fromY = area.top + area.height() * 0.30f
        val toY = area.top + area.height() * 0.82f
        val path = Path()
        path.moveTo(x, fromY)
        path.lineTo(x, toY)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                worker.postDelayed({ swipe(gen, remaining - 1) }, 220)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                finish(gen)
            }
        }
        if (!service.dispatchGesture(gesture, callback, worker)) finish(gen)
    }

    companion object {
        const val METHOD_AUTO = 0
        const val METHOD_SAFE = 1
        const val METHOD_SWIPE_ONLY = 2

        private const val MAX_NODES = 4000
        private const val MAX_STEPS = 400
        private const val MAX_DURATION_MS = 8000L
        private const val STEP_INTERVAL_MS = 45L
        private const val MIN_HEIGHT_PX = 200
    }
}
