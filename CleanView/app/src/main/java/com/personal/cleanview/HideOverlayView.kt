package com.personal.cleanview

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** 숨김모드에서 WebView 위에 덮는 드래그 선택 오버레이 */
class HideOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    /** 손을 떼면 선택 사각형(뷰 px 좌표)을 넘겨줌 */
    var onSelect: ((RectF) -> Unit)? = null

    private val dp = resources.displayMetrics.density
    private val red = Color.rgb(255, 59, 48)

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = red
        strokeWidth = 2 * dp
        pathEffect = DashPathEffect(floatArrayOf(8 * dp, 6 * dp), 0f)
    }
    private val fillPaint = Paint().apply { color = Color.argb(40, 255, 59, 48) }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 0, 0, 0) }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14 * dp
        textAlign = Paint.Align.CENTER
    }

    private var startX = 0f
    private var startY = 0f
    private var curX = 0f
    private var curY = 0f
    private var dragging = false
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb(60, 0, 0, 0))

        val msg = "숨길 배너 영역을 드래그하세요"
        val tw = labelText.measureText(msg)
        val cx = width / 2f
        val top = 10 * dp
        val h = 34 * dp
        rect.set(cx - tw / 2 - 16 * dp, top, cx + tw / 2 + 16 * dp, top + h)
        canvas.drawRoundRect(rect, h / 2, h / 2, labelBg)
        val fm = labelText.fontMetrics
        canvas.drawText(msg, cx, top + h / 2 - (fm.ascent + fm.descent) / 2, labelText)

        if (dragging) {
            currentRect(rect)
            canvas.drawRect(rect, fillPaint)
            canvas.drawRect(rect, strokePaint)
        }
    }

    private fun currentRect(out: RectF) {
        out.set(min(startX, curX), min(startY, curY), max(startX, curX), max(startY, curY))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x.coerceIn(0f, width.toFloat())
        val y = e.y.coerceIn(0f, height.toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = x; startY = y; curX = x; curY = y
                dragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                curX = x; curY = y
            }
            MotionEvent.ACTION_UP -> {
                curX = x; curY = y
                if (dragging) {
                    val r = RectF()
                    currentRect(r)
                    if (r.width() >= 12 * dp && r.height() >= 12 * dp) onSelect?.invoke(r)
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        invalidate()
        return true
    }
}
