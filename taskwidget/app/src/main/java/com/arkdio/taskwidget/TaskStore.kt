package com.arkdio.taskwidget

import android.content.Context
import com.arkdio.taskwidget.widget.TaskWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 0 = 대기, 1 = 진행, 2 = 완료 */
enum class Status { WAIT, PROGRESS, DONE;

    val label: String get() = when (this) { WAIT -> "대기"; PROGRESS -> "진행"; DONE -> "완료" }
    fun next(): Status = entries[(ordinal + 1) % entries.size]
}

data class Task(
    val id: String,
    val text: String,
    val status: Status,
    val changedAt: Long,
)

/**
 * Tasks live in app-private SharedPreferences as JSON. Every change re-sorts the list
 * (진행 → 대기 → 완료, most recently changed first) and refreshes the home-screen widgets.
 */
object TaskStore {
    private const val PREFS = "tasks"
    private const val KEY = "items"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()
    @Volatile private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _tasks.value = sorted(read(context.applicationContext))
            loaded = true
        }
    }

    fun get(context: Context, id: String): Task? {
        ensureLoaded(context)
        return _tasks.value.firstOrNull { it.id == id }
    }

    fun add(context: Context, text: String, status: Status) = mutate(context) {
        it + Task(UUID.randomUUID().toString(), text.trim(), status, System.currentTimeMillis())
    }

    fun update(context: Context, id: String, text: String, status: Status) = mutate(context) { list ->
        list.map { t ->
            if (t.id != id) t
            else t.copy(
                text = text.trim(),
                status = status,
                changedAt = if (t.status != status) System.currentTimeMillis() else t.changedAt,
            )
        }
    }

    fun cycle(context: Context, id: String) = mutate(context) { list ->
        list.map { if (it.id == id) it.copy(status = it.status.next(), changedAt = System.currentTimeMillis()) else it }
    }

    fun delete(context: Context, id: String) = mutate(context) { list -> list.filterNot { it.id == id } }

    private fun mutate(context: Context, change: (List<Task>) -> List<Task>) {
        val app = context.applicationContext
        ensureLoaded(app)
        synchronized(this) {
            val next = sorted(change(_tasks.value))
            _tasks.value = next
            write(app, next)
        }
        scope.launch { TaskWidget().updateAll(app) }
    }

    private val groupOrder = mapOf(Status.PROGRESS to 0, Status.WAIT to 1, Status.DONE to 2)

    private fun sorted(list: List<Task>) =
        list.sortedWith(compareBy<Task> { groupOrder.getValue(it.status) }.thenByDescending { it.changedAt })

    private fun read(context: Context): List<Task> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Task(
                    id = o.getString("id"),
                    text = o.getString("text"),
                    status = Status.entries.getOrElse(o.optInt("status")) { Status.WAIT },
                    changedAt = o.optLong("changedAt"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun write(context: Context, list: List<Task>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("text", it.text)
                    .put("status", it.status.ordinal)
                    .put("changedAt", it.changedAt)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
