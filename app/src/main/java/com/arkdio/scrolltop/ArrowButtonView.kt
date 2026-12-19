package com.arkdio.scrolltop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** 동그란 배경 위에 위쪽 화살표를 그리는 버튼. 떠 있는 버튼과 설정 미리보기에 같이 씁니다. */
class ArrowButtonView(context: Context) : View(context) {

    var iconStyle: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    var colorStyle: Int = 0
        set(value) {
            field = value
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = min(width, height).toFloat()
        if (s <= 0f) return

        val bg: Int
        val fg: Int
        val outline: Int
        when (colorStyle) {
            1 -> { bg = 0xFFFFFFFF.toInt(); fg = 0xFF202124.toInt(); outline = 0x40000000 }
            2 -> { bg = 0xFF1A73E8.toInt(); fg = 0xFFFFFFFF.toInt(); outline = 0x40FFFFFF }
            else -> { bg = 0xFF202124.toInt(); fg = 0xFFFFFFFF.toInt(); outline = 0x40FFFFFF }
        }

        canvas.save()
        canvas.translate((width - s) / 2f, (height - s) / 2f)

        val radius = s / 2f - s * 0.04f
        fill.color = bg
        canvas.drawCircle(s / 2f, s / 2f, radius, fill)
        stroke.color = outline
        stroke.strokeWidth = max(1f, s * 0.025f)
        canvas.drawCircle(s / 2f, s / 2f, radius, stroke)

        stroke.color = fg
        stroke.strokeWidth = s * 0.075f
        fill.color = fg
        path.reset()
        when (iconStyle) {
            1 -> { // 두 줄 화살표
                path.moveTo(s * 0.33f, s * 0.50f); path.lineTo(s * 0.50f, s * 0.33f); path.lineTo(s * 0.67f, s * 0.50f)
                path.moveTo(s * 0.33f, s * 0.68f); path.lineTo(s * 0.50f, s * 0.51f); path.lineTo(s * 0.67f, s * 0.68f)
                canvas.drawPath(path, stroke)
            }
            2 -> { // 채운 삼각형
                path.moveTo(s * 0.50f, s * 0.33f); path.lineTo(s * 0.70f, s * 0.63f); path.lineTo(s * 0.30f, s * 0.63f)
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawPath(path, stroke)
            }
            3 -> { // 꺾쇠
                path.moveTo(s * 0.31f, s * 0.59f); path.lineTo(s * 0.50f, s * 0.40f); path.lineTo(s * 0.69f, s * 0.59f)
                canvas.drawPath(path, stroke)
            }
            4 -> { // 맨 위 표시 (가로줄 + 화살표)
                path.moveTo(s * 0.32f, s * 0.29f); path.lineTo(s * 0.68f, s * 0.29f)
                path.moveTo(s * 0.50f, s * 0.73f); path.lineTo(s * 0.50f, s * 0.42f)
                path.moveTo(s * 0.34f, s * 0.57f); path.lineTo(s * 0.50f, s * 0.41f); path.lineTo(s * 0.66f, s * 0.57f)
                canvas.drawPath(path, stroke)
            }
            else -> { // 기본 화살표
                path.moveTo(s * 0.50f, s * 0.70f); path.lineTo(s * 0.50f, s * 0.31f)
                path.moveTo(s * 0.33f, s * 0.47f); path.lineTo(s * 0.50f, s * 0.30f); path.lineTo(s * 0.67f, s * 0.47f)
                canvas.drawPath(path, stroke)
            }
        }
        canvas.restore()
    }

    companion object {
        const val ICON_COUNT = 5
    }
}
