package com.arkdio.taskwidget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arkdio.taskwidget.ui.Bullet
import com.arkdio.taskwidget.ui.GlassScreen

/** Add (no extra) or edit (EXTRA_ID) a task. Opens over the home screen with a blurred backdrop. */
class EditTaskActivity : ComponentActivity() {
    companion object { const val EXTRA_ID = "task_id" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val existing = intent.getStringExtra(EXTRA_ID)?.let { TaskStore.get(this, it) }

        setContent {
            var text by rememberSaveable { mutableStateOf(existing?.text ?: "") }
            var status by rememberSaveable { mutableStateOf(existing?.status ?: Status.WAIT) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }

            fun save() {
                if (text.isBlank()) return
                if (existing == null) TaskStore.add(this@EditTaskActivity, text, status)
                else TaskStore.update(this@EditTaskActivity, existing.id, text, status)
                finish()
            }

            GlassScreen(onOutsideTap = { finish() }) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .safeDrawingPadding()
                        .imePadding()
                        .padding(horizontal = 32.dp)
                        // swallow taps on the form so only the empty area closes it
                        .clickable(remember { MutableInteractionSource() }, indication = null) {},
                ) {
                    Text(
                        if (existing == null) "새 업무" else "업무 수정",
                        color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.replace("\n", " ") },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { save() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        decorationBox = { inner ->
                            Box {
                                if (text.isEmpty()) Text(
                                    "무엇을 할까요?", color = Color.White.copy(alpha = 0.35f), fontSize = 24.sp,
                                )
                                inner()
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.35f))
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        for (s in Status.entries) {
                            val selected = s == status
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { status = s }.padding(vertical = 6.dp),
                            ) {
                                Bullet(s, size = 18.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    s.label,
                                    color = Color.White.copy(alpha = if (selected) 1f else 0.45f),
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(36.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (existing != null) {
                            Text(
                                "삭제", color = Color(0xFFFF8A80), fontSize = 16.sp,
                                modifier = Modifier.clickable {
                                    TaskStore.delete(this@EditTaskActivity, existing.id); finish()
                                }.padding(8.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            "취소", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp,
                            modifier = Modifier.clickable { finish() }.padding(8.dp),
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(
                            if (existing == null) "추가" else "저장",
                            color = Color.White.copy(alpha = if (text.isBlank()) 0.35f else 1f),
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(enabled = text.isNotBlank()) { save() }.padding(8.dp),
                        )
                    }
                }
            }
        }
    }
}
