package com.arkdio.taskwidget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkdio.taskwidget.ui.Bullet
import com.arkdio.taskwidget.ui.GlassScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Full list on a blurred backdrop, grouped 진행 / 대기 / 완료. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TaskStore.ensureLoaded(this)
        setContent {
            val tasks by TaskStore.tasks.collectAsStateWithLifecycle()
            GlassScreen {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp)) {
                    Spacer(Modifier.height(36.dp))
                    Text(
                        SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).format(Date()),
                        color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp,
                    )
                    Text("오늘", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(20.dp))
                    LazyColumn(Modifier.weight(1f)) {
                        for (status in listOf(Status.PROGRESS, Status.WAIT, Status.DONE)) {
                            val group = tasks.filter { it.status == status }
                            if (group.isEmpty()) continue
                            item(key = "h-$status") {
                                Text(
                                    status.label, color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                                )
                            }
                            items(group, key = { it.id }) { task -> TaskLine(task) }
                        }
                        if (tasks.isEmpty()) item {
                            Text("아직 업무가 없어요", color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp)
                        }
                    }
                    Text(
                        "+  새 업무",
                        color = Color.White, fontSize = 17.sp,
                        modifier = Modifier
                            .clickable { startActivity(Intent(this@MainActivity, EditTaskActivity::class.java)) }
                            .padding(vertical = 22.dp),
                    )
                }
            }
        }
    }

    @Composable
    private fun TaskLine(task: Task) {
        val done = task.status == Status.DONE
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Bullet(
                task.status, size = 24.dp,
                modifier = Modifier.clickable { TaskStore.cycle(this@MainActivity, task.id) }.padding(10.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                task.text,
                color = Color.White.copy(alpha = if (done) 0.4f else 1f),
                fontSize = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        startActivity(
                            Intent(this@MainActivity, EditTaskActivity::class.java)
                                .putExtra(EditTaskActivity.EXTRA_ID, task.id)
                        )
                    }
                    .padding(vertical = 10.dp),
            )
        }
    }
}
