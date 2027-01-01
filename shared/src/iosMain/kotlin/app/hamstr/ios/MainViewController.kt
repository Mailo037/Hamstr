package app.hamstr.ios

import androidx.compose.ui.window.ComposeUIViewController
import app.hamstr.data.DownloadStore
import app.hamstr.data.Downloads
import app.hamstr.data.Positions
import app.hamstr.data.Prefs
import app.hamstr.data.Subscriptions
import app.hamstr.engine.MediaLinks
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController {
    startHamstr()
    return ComposeUIViewController { IosApp() }
}

fun startHamstr() {
    IosPaths.downloads // made right away, so the Files app shows the folder
    DownloadStore.preload(IosPaths.data)
    Prefs.init(IosKeyValues("hamstr"))
    Positions.init(IosKeyValues("positions"))
    DownloadStore.init(IosPaths.data)
    repairDownloadPaths()
    Subscriptions.init(IosPaths.data)
    Playlists.init(IosPaths.data)
    Downloads.control = IosQueue
    IosQueue.start()
}

/** A hamstr: link, with the link to stash in it as it is or escaped. */
fun stashUrl(url: String) {
    val link = MediaLinks.find(url) ?: runCatching { java.net.URLDecoder.decode(url) }.getOrNull()?.let(MediaLinks::find) ?: return
    IosQueue.stash(link)
}

/** iOS moves the app container on reinstall; keep finished files findable by name. */
private fun repairDownloadPaths() {
    DownloadStore.tasks.value.forEach { task ->
        val path = task.filePath ?: return@forEach
        if (java.io.File(path).exists()) return@forEach
        val moved = java.io.File(IosPaths.downloads, java.io.File(path).name)
        if (moved.exists()) DownloadStore.update(task.id) { it.copy(filePath = moved.path) }
    }
}
