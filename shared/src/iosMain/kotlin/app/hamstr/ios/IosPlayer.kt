package app.hamstr.ios

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitViewController
import app.hamstr.data.DownloadTask
import app.hamstr.data.Positions
import app.hamstr.player.kindOf
import app.hamstr.player.Kind
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.seekToTime
import platform.AVKit.AVPlayerViewController
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSURL

@OptIn(ExperimentalForeignApi::class)
object IosPlayer {
    private val _current = MutableStateFlow<DownloadTask?>(null)
    val current: StateFlow<DownloadTask?> = _current.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    var player: AVPlayer? = null
        private set
    private var queue: List<DownloadTask> = emptyList()

    fun open(task: DownloadTask, from: List<DownloadTask>) {
        val path = task.filePath ?: return
        queue = from
        val url = NSURL.fileURLWithPath(path)
        val item = AVPlayerItem(uRL = url)
        val next = AVPlayer(playerItem = item)
        player?.pause()
        player = next
        _current.value = task
        val resume = Positions.all.value[task.id]
        if (resume != null && resume.position > 0) {
            next.seekToTime(CMTimeMake(resume.position, 1000))
        }
        next.play()
        _playing.value = true
        app.hamstr.ui.NowPlaying.id.value = task.id
        present(next)
    }

    fun toggle() {
        val p = player ?: return
        if (_playing.value) { p.pause(); _playing.value = false } else { p.play(); _playing.value = true }
    }

    fun show() {
        player?.let { present(it) }
    }

    fun close() {
        player?.pause()
        _current.value?.let { t ->
            Positions.save(t.id, 0, t.durationSec * 1000L)
        }
        presented?.dismissViewControllerAnimated(true, null)
        presented = null
        player = null
        _current.value = null
        _playing.value = false
        app.hamstr.ui.NowPlaying.id.value = null
    }

    private var presented: AVPlayerViewController? = null

    private fun present(player: AVPlayer) {
        val controller = AVPlayerViewController()
        controller.player = player
        presented?.dismissViewControllerAnimated(false, null)
        presented = controller
        rootController()?.presentViewController(controller, true, null)
    }

    private fun rootController(): platform.UIKit.UIViewController? {
        val app = platform.UIKit.UIApplication.sharedApplication
        val window = app.keyWindow ?: app.windows.firstOrNull() as? platform.UIKit.UIWindow
        var root = window?.rootViewController
        while (root?.presentedViewController != null) root = root.presentedViewController
        return root
    }

    fun playable(task: DownloadTask) = kindOf(task) == Kind.Video || kindOf(task) == Kind.Audio
}

@OptIn(ExperimentalForeignApi::class)
@Composable
fun PlayerSurface(modifier: Modifier = Modifier) {
    val player = IosPlayer.player ?: return
    UIKitViewController(
        modifier = modifier,
        factory = {
            AVPlayerViewController().also {
                it.player = player
                it.showsPlaybackControls = true
            }
        },
        update = { controller -> controller.player = player },
        properties = UIKitInteropProperties(interactionMode = null),
    )
}
