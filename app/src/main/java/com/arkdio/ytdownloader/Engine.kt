package com.arkdio.ytdownloader

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface EngineState {
    data object Initializing : EngineState
    data class Ready(val version: String) : EngineState
    data class Failed(val message: String) : EngineState
}

/**
 * Wraps yt-dlp (python) + ffmpeg bundled by youtubedl-android.
 *
 * yt-dlp supports YouTube, Instagram, TikTok, X and 1000+ other sites, but sites change
 * often, so the engine keeps itself up to date: it checks for a new yt-dlp release on
 * launch (at most every [AUTO_UPDATE_INTERVAL_MS]) and again when a download fails.
 */
object Engine {
    private const val PREFS = "engine"
    private const val KEY_LAST_CHECK = "last_update_check"
    private const val AUTO_UPDATE_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val UPDATE_WAIT_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateLock = Mutex()
    private val _state = MutableStateFlow<EngineState>(EngineState.Initializing)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    fun init(context: Context) {
        val app = context.applicationContext
        scope.launch {
            _state.value = try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                EngineState.Ready(versionOf(app))
            } catch (e: Exception) {
                EngineState.Failed(e.message ?: e.toString())
            }
            if (_state.value is EngineState.Ready && isUpdateDue(app)) {
                runCatching { updateLocked(app) }
            }
        }
    }

    /** Suspends until init finished. Returns true when the engine is usable. */
    suspend fun awaitReady(): Boolean =
        state.first { it !is EngineState.Initializing } is EngineState.Ready

    /** Waits (bounded) for a running background update so a download uses the new engine. */
    suspend fun awaitUpdateFinished() {
        withTimeoutOrNull(UPDATE_WAIT_MS) { updateLock.withLock { } }
    }

    /** Updates yt-dlp to the latest stable release. Returns a message for the user. */
    suspend fun update(context: Context): String = withContext(Dispatchers.IO) {
        if (!awaitReady()) return@withContext "엔진이 준비되지 않았어요"
        try {
            when (updateLocked(context.applicationContext)) {
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "이미 최신 버전이에요 (${currentVersion()})"
                else -> "엔진을 업데이트했어요 (${currentVersion()})"
            }
        } catch (e: Exception) {
            "업데이트 실패: ${e.message ?: e}"
        }
    }

    /** Silent update used before retrying a failed download. Returns true if a newer engine was installed. */
    suspend fun updateQuietly(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!awaitReady()) return@withContext false
        runCatching { updateLocked(context.applicationContext) == YoutubeDL.UpdateStatus.DONE }
            .getOrDefault(false)
    }

    private suspend fun updateLocked(app: Context): YoutubeDL.UpdateStatus? = updateLock.withLock {
        val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
        _state.value = EngineState.Ready(versionOf(app))
        status
    }

    private fun isUpdateDue(app: Context): Boolean {
        val last = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_CHECK, 0L)
        return System.currentTimeMillis() - last > AUTO_UPDATE_INTERVAL_MS
    }

    private fun currentVersion(): String = (state.value as? EngineState.Ready)?.version ?: "알 수 없음"

    private fun versionOf(app: Context): String =
        YoutubeDL.getInstance().version(app) ?: "기본 내장"
}
