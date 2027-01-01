package app.hamstr.ios

import androidx.compose.ui.window.ComposeUIViewController
import app.hamstr.data.DownloadStore
import app.hamstr.data.Downloads
import app.hamstr.data.Positions
import app.hamstr.data.Prefs
import app.hamstr.data.Subscriptions
import app.hamstr.nearby.DeviceKind
import app.hamstr.nearby.LanTransport
import app.hamstr.nearby.Nearby
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController {
    startHamstr()
    return ComposeUIViewController { IosApp() }
}

fun startHamstr() {
    IosPaths.data.mkdirs()
    documentsVisible()
    DownloadStore.preload(IosPaths.data)
    Prefs.init(IosKeyValues("hamstr"))
    Positions.init(IosKeyValues("positions"))
    DownloadStore.init(IosPaths.data)
    repairDownloadPaths()
    Subscriptions.init(IosPaths.data)
    Playlists.init(IosPaths.data)
    Nearby.init(
        IosKeyValues("nearby"),
        IosPaths.data,
        DeviceKind.Phone,
        UIDevice.currentDevice.name,
        listOf(LanTransport()),
    )
    Downloads.control = IosQueue
    IosQueue.start()
}

fun stashUrl(url: String) {
    IosQueue.stash(url)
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
