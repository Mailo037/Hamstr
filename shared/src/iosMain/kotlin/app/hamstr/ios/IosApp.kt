package app.hamstr.ios

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.hamstr.data.Backup
import app.hamstr.data.DownloadStore
import app.hamstr.data.DownloadTask
import app.hamstr.data.Downloads
import app.hamstr.data.LibrarySort
import app.hamstr.data.PendingCancel
import app.hamstr.data.Positions
import app.hamstr.data.Prefs
import app.hamstr.data.Status
import app.hamstr.data.Subscriptions
import app.hamstr.data.collapseVersions
import app.hamstr.engine.EngineState
import app.hamstr.engine.MediaLinks
import app.hamstr.player.kindOf
import app.hamstr.res.*
import app.hamstr.ui.AddSheet
import app.hamstr.ui.AsciiEffects
import app.hamstr.ui.BackupResult
import app.hamstr.ui.ClipOffer
import app.hamstr.ui.DataSettings
import app.hamstr.ui.EngineChoice
import app.hamstr.ui.FollowingSettings
import app.hamstr.ui.FormatDefaults
import app.hamstr.ui.FxRow
import app.hamstr.ui.HiddenSettings
import app.hamstr.ui.LanguageBlock
import app.hamstr.ui.LookBlocks
import app.hamstr.ui.Overlay
import app.hamstr.ui.StashScreen
import app.hamstr.ui.StorageUse
import app.hamstr.ui.TaskRow
import app.hamstr.ui.TourGate
import app.hamstr.ui.TourOverlay
import app.hamstr.ui.components.DragPillRow
import app.hamstr.ui.components.Group
import app.hamstr.ui.components.HButton
import app.hamstr.ui.components.Icon
import app.hamstr.ui.components.IconButton
import app.hamstr.ui.components.RasterBackground
import app.hamstr.ui.components.SearchField
import app.hamstr.ui.components.SettingRow
import app.hamstr.ui.components.Specs
import app.hamstr.ui.components.Txt
import app.hamstr.ui.components.edgeFade
import app.hamstr.ui.theme.Hamstr
import app.hamstr.ui.theme.HamstrTheme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import java.io.File

private fun appVersion(): String =
    NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0.13.0"

/** iOS keeps an app's language itself and reads it when the app starts, so a pick shows from the next start on. */
private fun useLanguage(tag: String) {
    val defaults = NSUserDefaults.standardUserDefaults
    if (tag.isEmpty()) defaults.removeObjectForKey("AppleLanguages") else defaults.setObject(listOf(tag), "AppleLanguages")
}

private enum class Tab(val label: StringResource, val icon: DrawableResource) {
    Stash(Res.string.tab_stash, Res.drawable.ic_download),
    Library(Res.string.tab_library, Res.drawable.ic_grid_view),
    Settings(Res.string.tab_settings, Res.drawable.ic_settings),
}

private enum class Page(val title: StringResource) {
    Appearance(Res.string.page_appearance),
    Motion(Res.string.page_motion),
    Downloads(Res.string.page_downloads),
    Following(Res.string.page_following),
    Playback(Res.string.page_playback),
    Engine(Res.string.page_engine),
    Hidden(Res.string.page_hidden),
    Data(Res.string.page_data),
    About(Res.string.page_about),
}

@Composable
fun IosApp() {
    HamstrTheme { Phone() }
}

@Composable
private fun Phone() {
    val c = Hamstr.colors
    val tasks by DownloadStore.tasks.collectAsState()
    val engine by IosQueue.engine.collectAsState()
    val playing by IosPlayer.current.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Stash) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var clipLink by remember { mutableStateOf<String?>(null) }
    var touring by rememberSaveable { mutableStateOf(TourGate.due()) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    var snack by remember { mutableStateOf<String?>(null) }
    val canceling by PendingCancel.pending.collectAsState()
    val visible = remember(tasks, canceling) { tasks.filterNot { it.hidden || it.id in canceling } }
    val scope = rememberCoroutineScope()
    val noClip = stringResource(Res.string.no_clipboard_link)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val padding = PaddingValues(top = top + 8.dp, bottom = bottom + 84.dp + if (playing != null) 72.dp else 0.dp)

    fun play(t: DownloadTask, from: List<DownloadTask>) {
        if (IosPlayer.playable(t)) IosPlayer.open(t, from) else snack = t.title
    }

    Box(Modifier.fillMaxSize().background(c.canvas)) {
        RasterBackground(Modifier.fillMaxWidth().height(top + 280.dp))
        val pager = rememberPagerState(initialPage = tab.ordinal) { Tab.entries.size }
        LaunchedEffect(tab) { if (pager.targetPage != tab.ordinal) pager.animateScrollToPage(tab.ordinal, animationSpec = Specs.enter()) }
        LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { tab = Tab.entries[it] } }
        HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
            when (Tab.entries[index]) {
                Tab.Stash -> StashScreen(
                    visible, engine, padding,
                    onAdd = {
                        val url = clipboardLink()
                        if (url != null) IosQueue.stash(url) else snack = noClip
                    },
                    onOpenAdd = { clipLink = clipboardLink(); adding = true },
                    onMenu = { t ->
                        when {
                            t.status.active -> {} // its swipe actions pause and cancel it
                            t.status == Status.Done && t.filePath?.let { File(it).exists() } == true -> play(t, visible.filter { it.status == Status.Done })
                            else -> Downloads.control.retry(listOf(t.id), updateFirst = false)
                        }
                    },
                    onPlay = ::play,
                    onHide = { list -> DownloadStore.setHidden(list.map { it.id }.toSet(), true) },
                    onRetryEngine = { IosQueue.retryStart() },
                    onShowAll = { tab = Tab.Library },
                    clip = clipLink?.let { ClipOffer(it) },
                    onClip = { take ->
                        val url = clipLink
                        clipLink = null
                        if (take && url != null) IosQueue.stash(url)
                    },
                )
                Tab.Library -> Library(visible, padding, ::play)
                Tab.Settings -> Settings(padding, engine, page, { page = it }, { touring = true })
            }
        }
        TabBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        if (playing != null) {
            MiniPlayer(playing!!, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 78.dp))
        }
        Overlay(visible = adding, onDismiss = { adding = false }) {
            AddSheet(
                // Read once when the sheet opens: iOS asks before every look at the clipboard.
                clipboardLink = clipLink,
                onLink = { IosQueue.stash(it); adding = false; tab = Tab.Stash },
                onFiles = { adding = false },
                onStash = { url, choice -> IosQueue.stash(url, choice); adding = false; tab = Tab.Stash },
            )
        }
        snack?.let {
            Txt(it, style = Hamstr.type.small, color = c.ink, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 160.dp).clip(RoundedCornerShape(14.dp)).background(c.raised).padding(12.dp))
            LaunchedEffect(it) { kotlinx.coroutines.delay(2600); snack = null }
        }
        TourOverlay(touring, onDone = { touring = false; TourGate.done() })
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = Hamstr.colors
    DragPillRow(
        count = Tab.entries.size,
        selected = selected.ordinal,
        onSelect = { onSelect(Tab.entries[it]) },
        itemHeight = 54.dp,
        pillRadius = 17.dp,
        pillColor = c.hover,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.overlay).padding(5.dp),
    ) { i, near ->
        val t = Tab.entries[i]
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(t.icon, tint = lerp(c.ghost, c.ink, near), size = 22.dp)
            Spacer(Modifier.height(3.dp))
            Txt(stringResource(t.label), style = Hamstr.type.small, color = lerp(c.ghost, c.ink, near), maxLines = 1)
        }
    }
}

@Composable
private fun Library(tasks: List<DownloadTask>, padding: PaddingValues, onPlay: (DownloadTask, List<DownloadTask>) -> Unit) {
    val c = Hamstr.colors
    var query by rememberSaveable { mutableStateOf("") }
    val done = remember(tasks, query) {
        val q = query.trim().lowercase()
        collapseVersions(tasks.filter { it.status == Status.Done && !it.hidden }).map { it.first }
            .filter { q.isEmpty() || listOfNotNull(it.title, it.uploader, it.source).any { s -> s.lowercase().contains(q) } }
            .sortedByDescending { it.finishedAt }
    }
    Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
        Txt(stringResource(Res.string.tab_library), style = Hamstr.type.title, modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
        SearchField(query, { query = it }, stringResource(Res.string.lib_search_hint), Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        if (done.isEmpty()) {
            Txt(stringResource(Res.string.lib_empty), style = Hamstr.type.small, color = c.ghost, modifier = Modifier.padding(6.dp))
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(done, key = { it.id }) { t ->
                    TaskRow(t, onClick = { onPlay(t, done) }, onLongClick = { onPlay(t, done) })
                }
            }
        }
    }
}

@Composable
private fun Settings(padding: PaddingValues, engine: EngineState, page: Page?, onPage: (Page?) -> Unit, onTour: () -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp).verticalScroll(scroll)) {
        if (page == null) {
            Txt(stringResource(Res.string.tab_settings), style = Hamstr.type.title, modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
            Group {
                Page.entries.forEachIndexed { i, p ->
                    if (i > 0) app.hamstr.ui.components.Divider()
                    SettingRow(stringResource(p.title), onClick = { onPage(p) }) {
                        Icon(Res.drawable.ic_chevron_right, tint = Hamstr.colors.ghost, size = 18.dp)
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(Res.drawable.ic_arrow_back, stringResource(Res.string.set_back), { onPage(null) })
                Txt(stringResource(page.title), style = Hamstr.type.title)
            }
            Spacer(Modifier.height(12.dp))
            when (page) {
                Page.Appearance -> Group {
                    LookBlocks()
                    val s by Prefs.settings.collectAsState()
                    LanguageBlock(s.language) { tag -> Prefs.edit { it.copy(language = tag) }; useLanguage(tag) }
                }
                Page.Motion -> {
                    val s by Prefs.settings.collectAsState()
                    Group {
                        FxRow(stringResource(Res.string.set_intro), stringResource(Res.string.set_intro_hint), s.intro) { v -> Prefs.edit { it.copy(intro = v) } }
                    }
                    Spacer(Modifier.height(16.dp))
                    AsciiEffects()
                }
                Page.Downloads -> {
                    FormatDefaults()
                    Spacer(Modifier.height(12.dp))
                    Group { app.hamstr.ui.ScheduleRows(charger = false) }
                }
                Page.Following -> FollowingSettings(onOpen = {})
                Page.Playback -> Group { app.hamstr.ui.EqualizerBlock() }
                Page.Engine -> {
                    Group { EngineChoice() }
                    Spacer(Modifier.height(12.dp))
                    Group {
                        SettingRow("yt-dlp", subtitle = when (engine) {
                            is EngineState.Ready -> engine.version
                            EngineState.Starting -> stringResource(Res.string.set_starting)
                            is EngineState.Broken -> engine.message
                        })
                    }
                }
                Page.Hidden -> HiddenSettings(onDelete = null, onHint = {}, onMenu = {})
                Page.Data -> DataSettings(
                    measure = {
                        StorageUse(
                            listOf(
                                StorageUse.Part(StorageUse.Kind.Downloads, folderSize(IosPaths.downloads)),
                                StorageUse.Part(StorageUse.Kind.App, folderSize(IosPaths.bundle) - IosPaths.engine.sumOf(::folderSize)),
                                StorageUse.Part(StorageUse.Kind.Engine, IosPaths.engine.sumOf(::folderSize)),
                                StorageUse.Part(StorageUse.Kind.Data, folderSize(IosPaths.data)),
                                StorageUse.Part(StorageUse.Kind.Cache, folderSize(IosPaths.cache)),
                            ),
                            free = IosPaths.documents.usableSpace,
                            total = IosPaths.documents.totalSpace,
                        )
                    },
                    clearCache = { folderSize(IosPaths.cache).also { IosPaths.cache.deleteRecursively(); IosPaths.cache.mkdirs() } },
                    export = {
                        val file = File(IosPaths.documents, Backup.fileName())
                        file.writeText(Backup.export(appVersion()))
                        BackupResult.Saved
                    },
                    import = { null },
                )
                Page.About -> Group {
                    SettingRow(stringResource(Res.string.set_version), subtitle = "Hamstr ${appVersion()}")
                    app.hamstr.ui.components.Divider()
                    SettingRow(stringResource(Res.string.set_tour), subtitle = stringResource(Res.string.set_tour_hint), onClick = onTour) {
                        Icon(Res.drawable.ic_chevron_right, tint = Hamstr.colors.ghost, size = 18.dp)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MiniPlayer(task: DownloadTask, modifier: Modifier = Modifier) {
    val c = Hamstr.colors
    val playing by IosPlayer.playing.collectAsState()
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.overlay).clickable { IosPlayer.show() }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Txt(task.title, style = Hamstr.type.bodyMedium, maxLines = 1)
            Txt(task.uploader ?: task.source.orEmpty(), style = Hamstr.type.small, color = c.muted, maxLines = 1)
        }
        IconButton(if (playing) Res.drawable.ic_pause else Res.drawable.ic_play_arrow, stringResource(if (playing) Res.string.player_pause else Res.string.player_play), { IosPlayer.toggle() })
        IconButton(Res.drawable.ic_close, stringResource(Res.string.player_close), { IosPlayer.close() })
    }
}
