package com.arkdio.taskwidget.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkdio.taskwidget.Status

/**
 * Full-screen glass backdrop. The window itself blurs the wallpaper behind it (Android 12+);
 * when the device has cross-window blur turned off we fall back to a darker tint so text stays readable.
 */
@Composable
fun GlassScreen(onOutsideTap: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val activity = LocalContext.current as Activity
    val blurOn = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activity.windowManager.isCrossWindowBlurEnabled
    }
    val tint = if (blurOn) Color(0x33000000) else Color(0xD91A1B22)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tint)
            .then(
                if (onOutsideTap != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOutsideTap,
                ) else Modifier
            ),
        content = content,
    )
}

/** Thin line bullet: ○ 대기, ◐ 진행, ● with check 완료. */
@Composable
fun Bullet(status: Status, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    val dim = size
    Canvas(modifier.size(dim)) {
        val stroke = dim.toPx() * 0.07f
        val r = this.size.minDimension / 2 - stroke
        val c = center
        when (status) {
            Status.WAIT -> drawCircle(Color.White.copy(alpha = 0.85f), r, c, style = Stroke(stroke))
            Status.PROGRESS -> {
                drawCircle(Color.White, r, c, style = Stroke(stroke))
                drawArc(
                    Color.White, 90f, 180f, useCenter = true,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                )
            }
            Status.DONE -> {
                drawCircle(Color.White, r + stroke / 2, c)
                val s = this.size.minDimension / 24f
                val check = Path().apply {
                    moveTo(8.5f * s, 12.2f * s)
                    lineTo(10.8f * s, 14.5f * s)
                    lineTo(15.5f * s, 9.7f * s)
                }
                drawPath(
                    check, Color(0xFF3A3A48),
                    style = Stroke(stroke * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}
