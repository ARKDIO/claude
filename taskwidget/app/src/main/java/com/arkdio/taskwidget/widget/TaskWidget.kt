package com.arkdio.taskwidget.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.arkdio.taskwidget.EditTaskActivity
import com.arkdio.taskwidget.MainActivity
import com.arkdio.taskwidget.R
import com.arkdio.taskwidget.Status
import com.arkdio.taskwidget.Task
import com.arkdio.taskwidget.TaskStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home-screen widget: one translucent glass box with a single list.
 * Tap a bullet → 대기 → 진행 → 완료 (list re-sorts itself). Tap text → edit. Tap + → add.
 * (Widgets cannot blur the wallpaper or take text input; those happen in the app screens.)
 */
class TaskWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        TaskStore.ensureLoaded(context)
        provideContent {
            val tasks by TaskStore.tasks.collectAsState()
            Content(tasks)
        }
    }

    @Composable
    private fun Content(tasks: List<Task>) {
        val white = ColorProvider(Color.White)
        val dim = ColorProvider(Color.White.copy(alpha = 0.6f))
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ImageProvider(R.drawable.widget_bg))
                .padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 10.dp),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(today(), style = TextStyle(color = dim, fontSize = 12.sp))
                    Text("오늘", style = TextStyle(color = white, fontSize = 21.sp, fontWeight = FontWeight.Medium))
                }
                Image(
                    provider = ImageProvider(R.drawable.ic_plus),
                    contentDescription = "업무 추가",
                    modifier = GlanceModifier.size(36.dp).padding(6.dp)
                        .clickable(actionStartActivity<EditTaskActivity>()),
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            if (tasks.isEmpty()) {
                Text(
                    "+ 를 눌러 업무를 추가해 보세요",
                    style = TextStyle(color = dim, fontSize = 14.sp),
                    modifier = GlanceModifier.padding(top = 8.dp)
                        .clickable(actionStartActivity<EditTaskActivity>()),
                )
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(tasks, itemId = { it.id.hashCode().toLong() }) { task -> TaskRow(task) }
                }
            }
        }
    }

    @Composable
    private fun TaskRow(task: Task) {
        val done = task.status == Status.DONE
        val idParam = actionParametersOf(TaskIdKey to task.id)
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(bulletFor(task.status)),
                contentDescription = task.status.label,
                modifier = GlanceModifier.size(30.dp).padding(5.dp)
                    .clickable(actionRunCallback<CycleStatusAction>(idParam)),
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                task.text,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(Color.White.copy(alpha = if (done) 0.4f else 1f)),
                    fontSize = 15.sp,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                ),
                modifier = GlanceModifier.defaultWeight()
                    .clickable(actionStartActivity<EditTaskActivity>(idParam)),
            )
        }
    }

    private fun today(): String =
        SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).format(Date())

    companion object {
        val TaskIdKey = ActionParameters.Key<String>(EditTaskActivity.EXTRA_ID)

        fun bulletFor(status: Status) = when (status) {
            Status.WAIT -> R.drawable.bullet_wait
            Status.PROGRESS -> R.drawable.bullet_progress
            Status.DONE -> R.drawable.bullet_done
        }
    }
}

/** Bullet tap: advance 대기 → 진행 → 완료 → 대기. TaskStore re-sorts and refreshes the widget. */
class CycleStatusAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskWidget.TaskIdKey] ?: return
        TaskStore.cycle(context, id)
    }
}

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}
