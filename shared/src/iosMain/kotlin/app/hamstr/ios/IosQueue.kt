package app.hamstr.ios

import app.hamstr.Log
import app.hamstr.data.Choice
import app.hamstr.data.DownloadControl
import app.hamstr.data.DownloadStore
import app.hamstr.data.DownloadTask
import app.hamstr.data.Downloads
import app.hamstr.data.FileChecks
import app.hamstr.data.FileNames
import app.hamstr.data.Mode
import app.hamstr.data.Prefs
import app.hamstr.data.Schedule
import app.hamstr.data.Stage
import app.hamstr.data.Status
import app.hamstr.data.Subscriptions
import app.hamstr.engine.EngineState
import app.hamstr.engine.Formats
import app.hamstr.engine.MediaInfo
import app.hamstr.engine.MediaJson
import app.hamstr.engine.MediaLinks
import app.hamstr.ioDispatcher
import app.hamstr.locked
import app.hamstr.nowMs
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** What a yt-dlp run printed, and what went wrong; [error] is null when nothing did. */
class YtDlpResult(val output: String, val error: String?)

/** Swift fills this in before the queue starts: run yt-dlp with these arguments, and stop the run under way. */
object YtDlpBridge {
    var run: ((List<String>) -> YtDlpResult)? = null
    var stop: (() -> Unit)? = null
}

object IosQueue : DownloadControl {
    private const val TAG = "HamstrIos"
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val _engine = MutableStateFlow<EngineState>(EngineState.Starting)
    val engine: StateFlow<EngineState> = _engine.asStateFlow()

    fun start() {
        scope.launch {
            DownloadStore.updateAll(persist = false, which = { it.status == Status.Queued && it.stage != null }) { it.copy(stage = null) }
            boot()
        }
        // The night switched off or moved: what it held goes now, or waits for the new hours.
        scope.launch {
            Prefs.settings.map { Triple(it.nightOnly, it.nightFrom, it.nightTo) }.distinctUntilChanged().drop(1).collect { release() }
        }
        // Once a minute: the night may have begun, a followed channel may be due.
        scope.launch {
            while (true) {
                delay(60_000)
                if (DownloadStore.tasks.value.any { it.status == Status.Queued && it.stage == Stage.WaitingForNight } && Schedule.dark(Prefs.settings.value)) release()
                if (Subscriptions.due()) checkFeedsNow(force = false)
            }
        }
    }

    /** Downloads the schedule held start over: [pump] holds them again if it still says so. */
    private fun release() {
        DownloadStore.updateAll(persist = false, which = { it.status == Status.Queued && it.stage?.held == true }) { it.copy(stage = null) }
        pump()
    }

    fun retryStart() {
        if (_engine.value is EngineState.Broken) scope.launch { boot() }
    }

    private suspend fun boot() {
        _engine.value = EngineState.Starting
        _engine.value = try {
            EngineState.Ready(ytDlp(listOf("--ignore-config", "--version")).trim())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "yt-dlp doesn't start", e)
            EngineState.Broken(e.message ?: e.toString())
        }
        pump()
        if (Subscriptions.due()) checkFeedsNow(force = false)
    }

    fun stash(url: String, choice: Choice = Prefs.settings.value.defaultChoice()) {
        DownloadStore.add(DownloadTask(url = url, title = url, thumbnail = null, source = null, durationSec = 0, choice = choice))
        pump()
    }

    override fun pause(id: String) = stop(id, Status.Paused)
    override fun cancel(id: String) = stop(id, Status.Canceled)
    override fun resume(id: String) = resumeAll(listOf(id))
    override fun retry(ids: List<String>, updateFirst: Boolean) = resumeAll(ids)
    override fun resumeAll(ids: List<String>) {
        val picked = ids.toHashSet()
        DownloadStore.updateAll(which = { it.id in picked }) { it.copy(status = Status.Queued, error = null, stage = null, attempts = 0, retryAt = 0) }
        pump()
    }

    override suspend fun feed(url: String): MediaInfo {
        val end = Subscriptions.listed(url)?.let { arrayOf("--playlist-end", it.toString()) }.orEmpty()
        return MediaJson.info(url, JSONObject(ytDlp(engineArgs("--dump-single-json", "--flat-playlist", "--yes-playlist", *end, "--", url))))
    }

    override fun checkFeeds() { scope.launch { checkFeedsNow(force = true) } }

    override suspend fun channelOf(t: DownloadTask): String? = t.channelUrl ?: runCatching {
        ytDlp(engineArgs("--skip-download", "--no-playlist", "--print", "%(channel_url,uploader_url)s", "--", t.url))
            .lines().firstOrNull { it.startsWith("http") }
    }.getOrNull()

    private suspend fun checkFeedsNow(force: Boolean) {
        if (_engine.value !is EngineState.Ready) return
        val n = Subscriptions.check({ feed(it) }, force) { tasks -> DownloadStore.addAll(tasks) }
        if (n > 0) pump()
    }

    private fun stop(id: String, status: Status) {
        val task = DownloadStore.get(id) ?: return
        if (!task.status.active && !(status == Status.Canceled && task.status == Status.Paused)) return
        DownloadStore.update(id) { it.copy(status = status, speed = "", etaSec = -1, stage = null) }
        jobs.remove(id)?.cancel()
        if (status == Status.Canceled) File(IosPaths.parts, id).deleteRecursively()
        pump()
    }

    private fun pump(): Unit = locked(this) {
        if (_engine.value !is EngineState.Ready) return
        val queued = DownloadStore.tasks.value.filter { it.status == Status.Queued && !jobs.containsKey(it.id) }.reversed() // oldest first
        val holds = HashMap<String, Stage>()
        val holding = Schedule.holds(Prefs.settings.value, charging = true)
        for (task in queued) {
            val hold = holding(task)
            if (hold != null) {
                if (task.stage != hold) holds[task.id] = hold
                continue
            }
            // One at a time, whatever the setting says: there is one Python, and it runs one yt-dlp.
            if (jobs.size >= 1) break
            val job = scope.launch(start = CoroutineStart.LAZY) { download(task) }
            jobs[task.id] = job
            job.invokeOnCompletion {
                jobs.remove(task.id, job)
                scope.launch { pump() }
            }
            job.start()
        }
        if (holds.isNotEmpty()) DownloadStore.updateAll(persist = false, which = { it.id in holds && it.status == Status.Queued }) { it.copy(stage = holds.getValue(it.id)) }
    }

    /**
     * The app has no FFmpeg, so nothing can be merged or converted: only files that come whole,
     * those the iPhone plays (MP4, M4A) first.
     */
    private fun format(c: Choice): String = when (c.mode) {
        Mode.Audio -> "ba[ext=m4a]/ba[ext=mp3]/b[ext=mp4]/ba/b"
        Mode.Custom -> c.customFormat.ifBlank { "b[ext=mp4]/b" }
        Mode.Video -> c.height?.let { "b[ext=mp4][height<=$it]/b[height<=$it]/b[ext=mp4]/b" } ?: "b[ext=mp4]/b"
    }

    private suspend fun download(task: DownloadTask) {
        DownloadStore.update(task.id) {
            if (it.status == Status.Queued) it.copy(status = Status.Running, error = null, stage = Stage.Resolving) else it
        }
        if (DownloadStore.get(task.id)?.status != Status.Running) return
        val work = File(IosPaths.parts, task.id).apply { mkdirs() }
        val playlist = if (Prefs.settings.value.playlists) "--yes-playlist" else "--no-playlist"
        try {
            val v = JSONObject(ytDlp(engineArgs("--dump-single-json", "--flat-playlist", playlist, "--", task.url)))
            val info = MediaJson.info(task.url, v)
            DownloadStore.update(task.id) {
                if (it.status != Status.Running) it else it.copy(
                    title = info.title, thumbnail = info.thumbnail ?: it.thumbnail, source = info.source ?: it.source,
                    durationSec = info.durationSec, uploader = info.uploader ?: it.uploader, mediaKey = it.mediaKey ?: info.key,
                    channelUrl = info.channelUrl ?: it.channelUrl, stage = null,
                )
            }
            val result = runYtDlp(
                engineArgs(
                    "-f", format(task.choice), "--no-mtime", playlist,
                    "-P", IosPaths.downloads.path, "-P", "temp:${work.path}", "-o", Formats.outputTemplate(task),
                    // One JSON line per finished file; a playlist leaves one per entry.
                    "--no-simulate", "--print", "after_move:%(.{filepath,title,thumbnail,duration,playlist_title})j",
                    "--", task.url,
                ),
            )
            val files = result.output.lines().filter { it.startsWith("{") }.mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
                .filter { o -> o.optString("filepath").let { it.isNotBlank() && File(it).exists() } }
            // A playlist whose songs mostly came keeps those; a single file that failed is a failure.
            if (result.error != null && (files.isEmpty() || v.optString("_type", "video") == "video")) throw IllegalStateException(reason(result.error))
            check(files.isNotEmpty()) { "The file didn't arrive" }
            finish(task, files)
            work.deleteRecursively()
        } catch (e: CancellationException) {
            // Paused: the part file stays and is resumed. Canceled: whatever was still written goes too.
            if (DownloadStore.get(task.id)?.status.let { it == null || it == Status.Canceled }) work.deleteRecursively()
            throw e
        } catch (e: Exception) {
            DownloadStore.update(task.id) {
                if (it.status == Status.Running) it.copy(status = Status.Failed, error = (e.message ?: e.toString()).take(600), speed = "", stage = null) else it
            }
        }
    }

    /** Puts what yt-dlp left on the list: the first file is [task]'s, a playlist's others join it as a group. */
    private fun finish(task: DownloadTask, files: List<JSONObject>) {
        val clean = Prefs.settings.value.cleanNames
        val entries = files.map { o -> o to File(o.getString("filepath")).let { if (clean) FileNames.tidy(it) else it } }
        val first = entries.first().second
        val grouped = entries.size > 1
        DownloadStore.update(task.id) {
            if (it.status != Status.Running) it else it.copy(
                status = Status.Done, progress = 1f, filePath = first.path, sizeBytes = first.length(),
                speed = "", etaSec = -1, finishedAt = nowMs(), stage = null,
                group = if (grouped) task.id else it.group,
                groupTitle = if (grouped) entries.firstNotNullOfOrNull { (o, _) -> o.optString("playlist_title").ifBlank { null } } ?: it.title else it.groupTitle,
            )
        }
        val base = DownloadStore.get(task.id)?.takeIf { it.status == Status.Done } ?: return
        DownloadStore.addAll(entries.drop(1).mapIndexed { i, (o, f) ->
            base.copy(
                id = UUID.randomUUID().toString(), title = o.optString("title").ifBlank { f.nameWithoutExtension },
                thumbnail = o.optString("thumbnail").ifBlank { null }, durationSec = o.optDouble("duration", 0.0).toInt(),
                filePath = f.path, sizeBytes = f.length(), createdAt = base.createdAt + i + 1, mediaKey = null,
            )
        })
        FileChecks.refresh()
    }

    private fun engineArgs(vararg args: String) = listOf(
        "--ignore-config", "--no-cache-dir", "--socket-timeout", "20", "--no-warnings",
    ) + args

    // The one Python runs one yt-dlp at a time; the others wait here, where they can still be canceled.
    private val python = Mutex()

    /** Runs yt-dlp; a run whose coroutine is canceled is stopped, and this returns once it is. */
    private suspend fun runYtDlp(args: List<String>): YtDlpResult = python.withLock {
        val run = YtDlpBridge.run ?: throw IllegalStateException("yt-dlp isn't ready")
        Log.i(TAG, "yt-dlp ${args.joinToString(" ")}")
        coroutineScope {
            val work = async(ioDispatcher) { run(args) }
            try {
                work.await()
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    // Asked again until it ends: the first time it may not have begun, or is deep in a socket.
                    while (!work.isCompleted) {
                        YtDlpBridge.stop?.invoke()
                        withTimeoutOrNull(500) { work.join() }
                    }
                }
                throw e
            }
        }
    }

    /** What yt-dlp printed; throws with its reason when it failed. */
    private suspend fun ytDlp(args: List<String>): String {
        val result = runYtDlp(args)
        result.error?.let { throw IllegalStateException(reason(it)) }
        return result.output
    }

    /** The line that says why, out of everything yt-dlp wrote on its way. */
    private fun reason(error: String): String =
        error.lines().lastOrNull { "ERROR" in it }?.substringAfter("ERROR: ") ?: error.lines().lastOrNull { it.isNotBlank() } ?: "yt-dlp failed"
}

fun clipboardLink(): String? {
    val text = platform.UIKit.UIPasteboard.generalPasteboard.string
    return text?.let(MediaLinks::find)
}
