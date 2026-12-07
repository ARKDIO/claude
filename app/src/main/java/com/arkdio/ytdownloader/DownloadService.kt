package com.arkdio.ytdownloader

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    @Volatile private var cancelled = false
    private var lastNotify = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Must enter the foreground quickly after startForegroundService().
        enterForeground(progressNotification("준비 중이에요…", null))

        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelled = true
                YoutubeDL.getInstance().destroyProcessById(PROCESS_ID)
                job?.cancel()
                if (job == null) finish()
            }

            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL)
                val mode = Mode.entries[intent.getIntExtra(EXTRA_MODE, 0)]
                val quality = Quality.entries[intent.getIntExtra(EXTRA_QUALITY, 0)]
                if (url != null && job?.isActive != true) {
                    cancelled = false
                    job = scope.launch {
                        try {
                            runDownload(url, mode, quality)
                        } finally {
                            job = null
                            finish()
                        }
                    }
                }
            }

            else -> if (job == null) finish()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun runDownload(url: String, mode: Mode, quality: Quality) {
        var title: String? = null
        var part = 0
        fun running(stage: String, percent: Float?, eta: Long = -1) {
            val s = DownloadStatus.Running(mode, stage, percent, eta, title)
            DownloadCenter.set(s)
            notifyProgress(s)
        }

        running("엔진을 준비하는 중이에요…", null)
        if (!Engine.awaitReady()) {
            val err = (Engine.state.value as? EngineState.Failed)?.message ?: "알 수 없는 오류"
            fail("다운로드 엔진을 시작하지 못했어요: $err")
            return
        }

        // Wait for a background engine update (started on launch) so we use the newest yt-dlp.
        Engine.awaitUpdateFinished()

        val workDir = File(cacheDir, "downloads")
        var lastError: Throwable? = null
        try {
            for (attempt in 1..MAX_ATTEMPTS) {
                if (cancelled) throw CancellationException()
                workDir.deleteRecursively()
                workDir.mkdirs()
                part = 0
                if (attempt > 1) {
                    // Sites change often: grab the newest engine before trying again.
                    running("다른 방법으로 다시 시도하는 중이에요 ($attempt/$MAX_ATTEMPTS)…", null)
                    if (attempt == 2) Engine.updateQuietly(this)
                } else {
                    running("영상 정보를 가져오는 중이에요…", null)
                }
                try {
                    val request = buildRequest(url, mode, quality, workDir, attempt)
                    YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, eta, line ->
                        when {
                            line.contains("Destination:") && line.startsWith("[download]") -> {
                                part++
                                val name = File(line.substringAfter("Destination:").trim()).name
                                title = name.substringBeforeLast(ID_SEPARATOR, name).ifBlank { title }
                                running(stageLabel(mode, part), 0f, -1)
                            }

                            line.startsWith("[Merger]") -> running("영상과 소리를 합치는 중이에요…", null)
                            line.startsWith("[ExtractAudio]") -> running("오디오를 정리하는 중이에요…", null)
                            line.startsWith("[download]") && progress >= 0f ->
                                running(stageLabel(mode, part), progress.coerceIn(0f, 100f), eta)
                        }
                    }
                    if (cancelled) throw CancellationException()

                    val output = workDir.listFiles()
                        ?.filter { it.isFile && it.length() > 0 && !isTempFile(it.name) }
                        ?.maxByOrNull { it.length() }
                        ?: throw IllegalStateException("다운로드된 파일을 찾지 못했어요")

                    val cleanTitle = output.name.substringBeforeLast(ID_SEPARATOR, output.nameWithoutExtension)
                        .ifBlank { "video" }
                    title = cleanTitle
                    running("저장하는 중이에요…", null)
                    val saved = MediaSaver.save(
                        context = this,
                        source = output,
                        displayName = "$cleanTitle.${output.extension}",
                        isVideo = mode == Mode.VIDEO,
                    )
                    val done = DownloadStatus.Done(cleanTitle, saved.uri, saved.mime, saved.location)
                    DownloadCenter.set(done)
                    notifyDone(done)
                    return
                } catch (e: Throwable) {
                    if (cancelled || e is CancellationException || e is YoutubeDL.CanceledException) throw e
                    lastError = e
                    if (!isRetryable(e)) break
                }
            }
            val err = lastError ?: IllegalStateException("알 수 없는 오류")
            fail(friendlyError(err), needsLogin = InstagramSession.isInstagramUrl(url) && isLoginError(err))
        } catch (e: Throwable) {
            if (cancelled || e is CancellationException || e is YoutubeDL.CanceledException) {
                DownloadCenter.set(DownloadStatus.Failed("다운로드를 취소했어요"))
            } else {
                fail(friendlyError(e))
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun isLoginError(e: Throwable): Boolean {
        val m = e.message ?: return false
        return listOf("empty media response", "login required", "rate-limit", "cookies", "private account")
            .any { m.contains(it, ignoreCase = true) }
    }

    /** Errors that no retry can fix. */
    private fun isRetryable(e: Throwable): Boolean {
        val m = e.message ?: return true
        if (isLoginError(e) && !InstagramSession.isLoggedIn(this)) return false
        return listOf(
            "Private video", "private account", "Video unavailable", "This video has been removed",
            "There is no video in this post", "members-only", "age-restricted",
        ).none { m.contains(it, ignoreCase = true) }
    }

    /**
     * Works for any site yt-dlp supports (YouTube, Shorts, Instagram Reels, TikTok, X, …).
     * Later attempts add fallbacks: IPv4 only (fixes many HTTP 403s), alternative YouTube
     * clients, and finally a single pre-merged file if merging separate streams keeps failing.
     */
    private fun buildRequest(
        url: String, mode: Mode, quality: Quality, workDir: File, attempt: Int,
    ): YoutubeDLRequest {
        // Instagram/TikTok titles are often long captions; keep file names short.
        val template = "${workDir.absolutePath}/%(title).80B$ID_SEPARATOR%(id)s.%(ext)s"
        return YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--newline")
            addOption("--retries", 5)
            addOption("--fragment-retries", 5)
            addOption("-o", template)
            // Instagram mostly refuses anonymous downloads: use the in-app login session if any.
            if (InstagramSession.isInstagramUrl(url) && InstagramSession.isLoggedIn(this@DownloadService)) {
                addOption("--cookies", InstagramSession.cookieFile(this@DownloadService).absolutePath)
            }
            if (attempt >= 2) {
                addOption("--force-ipv4")
                addOption("--extractor-args", "youtube:player_client=default,tv,web_safari,mweb")
            }
            if (attempt >= 3) {
                // Last resort: best single file that already contains video + audio.
                when (mode) {
                    Mode.VIDEO -> addOption("-f", "b/bv*+ba")
                    Mode.AUDIO -> {
                        addOption("-f", "ba/b")
                        addOption("-x")
                        addOption("--audio-format", "m4a")
                    }
                }
                if (mode == Mode.VIDEO) {
                    quality.maxRes?.let { addOption("-S", "res:$it") }
                    addOption("--merge-output-format", "mp4")
                }
                return@apply
            }
            when (mode) {
                Mode.VIDEO -> {
                    // Best video stream (within the chosen limit) + best audio, merged into
                    // MP4 by stream copy — no re-encoding, so no quality loss.
                    // AAC audio is preferred so the file plays everywhere, including the Gallery.
                    if (quality.compat) {
                        // H.264 video plays on practically every device.
                        addOption("-f", "bv*[vcodec^=avc]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
                    } else {
                        addOption("-f", "bv*+ba[ext=m4a]/bv*+ba/b")
                    }
                    // "res:N" = prefer the largest resolution not above N (works for
                    // vertical Shorts too, since it compares the shorter side).
                    quality.maxRes?.let { addOption("-S", "res:$it") }
                    addOption("--merge-output-format", "mp4")
                }

                Mode.AUDIO -> {
                    // Best audio stream, kept without re-encoding when possible.
                    addOption("-f", "ba[ext=m4a]/ba/b")
                    addOption("-x")
                    addOption("--audio-format", "m4a")
                    addOption("--audio-quality", "0")
                }
            }
        }
    }

    private fun stageLabel(mode: Mode, part: Int): String = when (mode) {
        Mode.AUDIO -> "오디오를 받는 중이에요"
        Mode.VIDEO -> when (part) {
            0, 1 -> "영상을 받는 중이에요 (1/2)"
            else -> "소리를 받는 중이에요 (2/2)"
        }
    }

    private fun isTempFile(name: String) =
        name.endsWith(".part") || name.endsWith(".ytdl") || name.contains(".temp.") ||
            Regex("""\.f\d[\w-]*\.\w+$""").containsMatchIn(name)

    private fun fail(message: String, needsLogin: Boolean = false) {
        DownloadCenter.set(DownloadStatus.Failed(message, needsLogin))
        val n = NotificationCompat.Builder(this, App.CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("다운로드 실패")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        notificationManager().notify(NOTIFICATION_RESULT, n)
    }

    private fun friendlyError(e: Throwable): String {
        val raw = e.message ?: e.toString()
        val errorLine = raw.lines().lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()
        val msg = errorLine ?: raw.lines().lastOrNull { it.isNotBlank() } ?: raw
        return when {
            msg.contains("Unsupported URL", true) -> "지원하지 않는 사이트예요. 링크를 확인해 주세요"
            msg.contains("Sign in to confirm", true) ->
                "유튜브가 로그인 확인을 요구하고 있어요. 잠시 후 다시 시도해 주세요"
            msg.contains("[Instagram]", true) && (
                msg.contains("empty media response", true) || msg.contains("login required", true) ||
                    msg.contains("rate-limit", true) || msg.contains("cookies", true)
                ) ->
                if (InstagramSession.isLoggedIn(this))
                    "인스타그램이 막았어요. 비공개 게시물이거나 잠시 제한됐어요. 조금 뒤 다시 해 주세요"
                else "인스타그램 로그인이 필요해요"
            msg.contains("login required", true) || msg.contains("rate-limit", true) ||
                msg.contains("private account", true) ->
                "로그인이 필요한 게시물이에요 (비공개 계정이거나 잠시 제한됐어요)"
            msg.contains("There is no video", true) || msg.contains("No video formats", true) ->
                "영상이 없는 게시물이에요 (사진은 받을 수 없어요)"
            msg.contains("Private video", true) -> "비공개 영상이라 받을 수 없어요"
            msg.contains("Video unavailable", true) -> "삭제됐거나 볼 수 없는 영상이에요"
            msg.contains("HTTP Error 403", true) ->
                "사이트가 다운로드를 막았어요. 잠시 후 다시 시도해 주세요"
            msg.contains("Unable to resolve host", true) || msg.contains("Network", true) ->
                "인터넷 연결을 확인해 주세요"
            else -> msg.take(300)
        }
    }

    // ---------- notifications ----------

    private fun enterForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_PROGRESS, notification, type)
    }

    private fun notifyProgress(s: DownloadStatus.Running) {
        val now = System.currentTimeMillis()
        if (s.percent != null && now - lastNotify < 700) return
        lastNotify = now
        val text = buildString {
            append(s.stage)
            s.percent?.let { append(" · ${it.toInt()}%") }
        }
        notificationManager().notify(NOTIFICATION_PROGRESS, progressNotification(text, s))
    }

    private fun progressNotification(text: String, s: DownloadStatus.Running?): Notification {
        val cancel = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, App.CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(s?.title ?: "다운로드")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, s?.percent?.toInt() ?: 0, s?.percent == null)
            .setContentIntent(openAppIntent())
            .addAction(0, "취소", cancel)
            .build()
    }

    private fun notifyDone(d: DownloadStatus.Done) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(d.uri, d.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(
            this, 2, view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, App.CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("다운로드 완료 🎉")
            .setContentText("${d.title} → ${d.location}")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        notificationManager().notify(NOTIFICATION_RESULT, n)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    companion object {
        private const val ACTION_START = "com.arkdio.ytdownloader.START"
        private const val ACTION_CANCEL = "com.arkdio.ytdownloader.CANCEL"
        private const val EXTRA_URL = "url"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_QUALITY = "quality"
        private const val PROCESS_ID = "yt-download"
        private const val ID_SEPARATOR = " ~"
        private const val NOTIFICATION_PROGRESS = 1
        private const val NOTIFICATION_RESULT = 2
        private const val MAX_ATTEMPTS = 3

        fun start(context: Context, url: String, mode: Mode, quality: Quality) {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_MODE, mode.ordinal)
                .putExtra(EXTRA_QUALITY, quality.ordinal)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
