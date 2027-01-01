package app.hamstr.ui
import app.hamstr.ioDispatcher

import androidx.compose.runtime.*
import app.hamstr.data.Prefs
import app.hamstr.engine.YoutubeSession
import app.hamstr.res.*
import app.hamstr.ui.components.Divider
import app.hamstr.ui.components.SettingRow
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource
import java.io.InputStream

@Composable
fun YoutubeSettings(session: YoutubeSession, pick: suspend () -> InputStream?) {
    val scope = rememberCoroutineScope()
    val settings by Prefs.settings.collectAsState()
    var saved by remember { mutableStateOf(session.present) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun change(remove: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                failed = false
                if (remove) withContext(ioDispatcher) { session.remove() }
                else {
                    val stream = pick() ?: return@launch
                    stream.use { withContext(ioDispatcher) { session.save(it) } }
                }
                saved = session.present
                Prefs.edit { it.copy(youtubeGuest = !saved) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    Divider()
    FxRow(
        stringResource(Res.string.youtube_guest),
        stringResource(if (saved) Res.string.youtube_guest_saved else Res.string.youtube_guest_hint),
        settings.youtubeGuest || !saved,
    ) { guest ->
        if (!busy) {
            if (!guest && !saved) change(false)
            else Prefs.edit { it.copy(youtubeGuest = guest) }
        }
    }
    Divider()
    SettingRow(
        stringResource(if (saved) Res.string.youtube_replace else Res.string.youtube_import),
        subtitle = stringResource(if (failed) Res.string.youtube_invalid else Res.string.youtube_hint),
        onClick = { change(false) },
    )
    if (saved) {
        Divider()
        SettingRow(stringResource(Res.string.youtube_remove), onClick = { change(true) })
    }
}
