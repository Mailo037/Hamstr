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
import platform.AVFoundation.addPeriodicTimeObserverForInterval
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.removeTimeObserver
import platform.AVFoundation.seekToTime
import platform.AVKit.AVPlayerViewController
import platform.CoreMedia.CMTimeGetSeconds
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
        leave()
        player = next
        _current.value = task
        // Called every few seconds, and whenever playing starts or stops, also from the system's own controls.
        observer = next.addPeriodicTimeObserverForInterval(CMTimeMake(5, 1), null) { _ ->
            _playing.value = next.rate > 0f
            keepPosition()
        }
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
        if (p.rate > 0f) p.pause() else p.play()
        _playing.value = p.rate > 0f
    }

    fun show() {
        player?.let { present(it) }
    }

    private var observer: Any? = null

    /** Remembers where the current file is, to go on from there next time. */
    private fun keepPosition() {
        val task = _current.value ?: return
        val p = player ?: return
        val at = CMTimeGetSeconds(p.currentTime())
        val total = task.durationSec.takeIf { it > 0 }?.toDouble() ?: p.currentItem?.let { CMTimeGetSeconds(it.duration) } ?: return
        // Not known (NaN) until the file is open.
        if (at.isFinite() && total.isFinite() && at > 0) Positions.save(task.id, (at * 1000).toLong(), (total * 1000).toLong())
    }

    private fun leave() {
        val p = player ?: return
        keepPosition()
        observer?.let { p.removeTimeObserver(it) }
        observer = null
        p.pause()
    }

    fun close() {
        leave()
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
