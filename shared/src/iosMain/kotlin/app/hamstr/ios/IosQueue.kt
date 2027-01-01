package app.hamstr.ios

import app.hamstr.Log
import app.hamstr.data.Choice
import app.hamstr.data.DownloadControl
import app.hamstr.data.DownloadStore
import app.hamstr.data.DownloadTask
import app.hamstr.data.Downloads
import app.hamstr.data.FileNames
import app.hamstr.data.Mode
import app.hamstr.data.Prefs
import app.hamstr.data.Schedule
import app.hamstr.data.Stage
import app.hamstr.data.Status
import app.hamstr.data.Subscriptions
import app.hamstr.engine.EngineState
import app.hamstr.engine.Failures
import app.hamstr.engine.Formats
import app.hamstr.engine.MediaInfo
import app.hamstr.engine.MediaJson
import app.hamstr.engine.MediaLinks
import app.hamstr.ioDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import platform.Foundation.NSString
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Swift fills this in before the queue starts: run yt-dlp with these arguments and return stdout. */
object YtDlpBridge {
    var run: ((List<String>) -> String)? = null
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
        scope.launch {
            while (true) {
                delay(60_000)
                if (Subscriptions.due()) checkFeedsNow(force = false)
            }
        }
    }

    fun retryStart() {
        if (_engine.value is EngineState.Broken) scope.launch { boot() }
    }

    private suspend fun boot() {
        _engine.value = EngineState.Starting
        _engine.value = try {
            withContext(ioDispatcher) {
                val version = ytDlp(listOf("--ignore-config", "--version")).trim()
                EngineState.Ready(version)
            }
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
        val json = withContext(ioDispatcher) { ytDlp(engineArgs("--dump-single-json", "--flat-playlist", "--yes-playlist", "--", url)) }
        return MediaJson.info(url, JSONObject(json))
    }

    override fun checkFeeds() { scope.launch { checkFeedsNow(force = true) } }

    override suspend fun channelOf(t: DownloadTask): String? = t.channelUrl ?: runCatching {
        withContext(ioDispatcher) {
            ytDlp(engineArgs("--skip-download", "--no-playlist", "--print", "%(channel_url,uploader_url)s", "--", t.url))
                .lines().firstOrNull { it.startsWith("http") }
        }
    }.getOrNull()

    private suspend fun checkFeedsNow(force: Boolean) {
        if (_engine.value !is EngineState.Ready) return
        val n = Subscriptions.check({ feed(it) }, force) { tasks -> DownloadStore.addAll(tasks) }
        if (n > 0) pump()
    }

    private fun stop(id: String, status: Status) {
        DownloadStore.update(id) { it.copy(status = status, speed = "", etaSec = -1, stage = null) }
        jobs.remove(id)?.cancel()
        pump()
    }

    private fun pump() {
        if (_engine.value !is EngineState.Ready) return
        val s = Prefs.settings.value
        val max = s.parallel.coerceIn(1, 3)
        val queued = DownloadStore.tasks.value.filter { it.status == Status.Queued && !jobs.containsKey(it.id) }.reversed()
        val holds = HashMap<String, Stage>()
        val holding = Schedule.holds(s, charging = true)
        for (task in queued) {
            val hold = holding(task)
            if (hold != null) {
                if (task.stage != hold) holds[task.id] = hold
                continue
            }
            if (jobs.size >= max) break
            val job = scope.launch { download(task) }
            jobs[task.id] = job
            job.invokeOnCompletion {
                jobs.remove(task.id, job)
                scope.launch { pump() }
            }
        }
        if (holds.isNotEmpty()) DownloadStore.updateAll(persist = false, which = { it.id in holds && it.status == Status.Queued }) { it.copy(stage = holds.getValue(it.id)) }
    }

    private suspend fun download(task: DownloadTask) {
        DownloadStore.update(task.id) {
            if (it.status == Status.Queued) it.copy(status = Status.Running, error = null, stage = Stage.Resolving) else it
        }
        if (DownloadStore.get(task.id)?.status != Status.Running) return
        val work = File(IosPaths.parts, task.id).apply { mkdirs() }
        try {
            val json = withContext(ioDispatcher) {
                ytDlp(engineArgs("--dump-single-json", if (Prefs.settings.value.playlists) "--yes-playlist" else "--no-playlist", "--", task.url))
            }
            val v = JSONObject(json)
            val info = MediaJson.info(task.url, v)
            DownloadStore.update(task.id) {
                if (it.status != Status.Running) it else it.copy(
                    title = info.title, thumbnail = info.thumbnail ?: it.thumbnail, source = info.source ?: it.source,
                    durationSec = info.durationSec, uploader = info.uploader ?: it.uploader, mediaKey = it.mediaKey ?: info.key,
                    channelUrl = info.channelUrl ?: it.channelUrl,
                )
            }
            IosPaths.downloads.mkdirs()
            val format = when (task.choice.mode) {
                Mode.Audio -> "ba/b"
                Mode.Custom -> task.choice.customFormat.ifBlank { "b" }
                else -> task.choice.height?.let { "b[height<=$it]/b" } ?: "b"
            }
            val output = File(IosPaths.downloads, Formats.outputTemplate(task).replace("%(title).150B", FileNames.cleanName(info.title).take(80)).replace("%(id)s", info.id ?: task.id).replace("%(ext)s", "%(ext)s"))
            withContext(ioDispatcher) {
                ytDlp(
                    engineArgs(
                        "-f", format, "--no-mtime", "--newline",
                        "-o", File(IosPaths.downloads, "%(title).80B [%(id)s].%(ext)s").path,
                        "--", task.url,
                    ),
                )
            }
            val file = IosPaths.downloads.listFiles()?.filter { it.isFile && it.lastModified() >= task.createdAt - 5_000 }
                ?.maxByOrNull { it.lastModified() }
                ?: throw IllegalStateException("The file didn't arrive")
            DownloadStore.update(task.id) {
                it.copy(status = Status.Done, progress = 1f, filePath = file.path, sizeBytes = file.length(), finishedAt = app.hamstr.nowMs(), stage = null, speed = "", etaSec = -1)
            }
        } catch (e: Exception) {
            if (DownloadStore.get(task.id)?.status == Status.Running) {
                DownloadStore.update(task.id) { it.copy(status = Status.Failed, error = e.message ?: e.toString(), stage = null) }
            }
        } finally {
            work.deleteRecursively()
        }
    }

    private fun engineArgs(vararg args: String) = listOf(
        "--ignore-config", "--no-cache-dir", "--socket-timeout", "20", "--no-warnings",
    ) + args

    private fun ytDlp(args: List<String>): String {
        val run = YtDlpBridge.run ?: throw IllegalStateException("yt-dlp isn't ready")
        Log.i(TAG, "yt-dlp ${args.joinToString(" ")}")
        return run(args)
    }
}

fun clipboardLink(): String? {
    val text = platform.UIKit.UIPasteboard.generalPasteboard.string
    return text?.let(MediaLinks::find)
}
