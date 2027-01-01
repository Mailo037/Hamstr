package app.hamstr.ios

import app.hamstr.data.AtomicJson
import app.hamstr.data.DownloadStore
import app.hamstr.data.DownloadTask
import app.hamstr.data.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class UserList(val id: String, val name: String, val ids: List<String>, val createdAt: Long = app.hamstr.nowMs())

data class Playlist(val id: String, val name: String, val items: List<DownloadTask>, val downloaded: Boolean) {
    val favorites get() = id == Playlists.FAVORITES
    val songs get() = items.isNotEmpty() && items.all { it.choice.mode == app.hamstr.data.Mode.Audio }
}

object Playlists {
    private const val GROUP = "group:"
    private const val LIST = "list:"
    private const val FAVORITES_ID = "favorites"
    const val FAVORITES = LIST + FAVORITES_ID

    private val _lists = MutableStateFlow<List<UserList>>(emptyList())
    val lists: StateFlow<List<UserList>> = _lists.asStateFlow()
    private lateinit var file: File
    private val saves = Channel<Unit>(Channel.CONFLATED)
    private val scope = CoroutineScope(SupervisorJob() + app.hamstr.ioDispatcher)

    fun init(dir: File) {
        if (::file.isInitialized) return
        file = File(dir, "playlists.json")
        _lists.value = runCatching { decode(AtomicJson(file).read()) }.getOrDefault(emptyList())
        scope.launch {
            for (ignored in saves) runCatching { AtomicJson(file).write(encode()) }
        }
    }

    fun encode(lists: List<UserList> = _lists.value): String = JSONArray().apply {
        lists.forEach { l ->
            put(JSONObject().apply {
                put("id", l.id); put("name", l.name); put("createdAt", l.createdAt)
                put("ids", JSONArray(l.ids))
            })
        }
    }.toString()

    fun decode(text: String): List<UserList> = JSONArray(text).let { a ->
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val ids = o.optJSONArray("ids") ?: JSONArray()
            UserList(o.getString("id"), o.optString("name"), List(ids.length()) { ids.getString(it) }, o.optLong("createdAt"))
        }
    }

    fun all(tasks: List<DownloadTask>, lists: List<UserList> = _lists.value): List<Playlist> {
        val done = tasks.filter { it.status == Status.Done && !it.hidden }
        val byId = done.associateBy { it.id }
        val own = lists.sortedWith(compareByDescending<UserList> { it.id == FAVORITES_ID }.thenByDescending { it.createdAt })
            .filter { it.id != FAVORITES_ID || it.ids.any(byId::containsKey) }
            .map { l -> Playlist(LIST + l.id, l.name, l.ids.mapNotNull(byId::get), downloaded = false) }
        val groups = done.filter { it.group != null }.groupBy { it.group!! }.map { (g, items) ->
            val sorted = items.sortedBy { it.createdAt }
            Playlist(GROUP + g, sorted.firstNotNullOfOrNull { it.groupTitle } ?: "", sorted, downloaded = true)
        }.sortedByDescending { p -> p.items.maxOf { it.createdAt } }
        return own + groups.filter { it.items.size > 1 }
    }

    fun isFavorite(task: DownloadTask) = _lists.value.any { it.id == FAVORITES_ID && task.id in it.ids }

    fun toggleFavorite(task: DownloadTask, name: String): Boolean {
        val now = !isFavorite(task)
        _lists.update { all ->
            val fav = all.firstOrNull { it.id == FAVORITES_ID }
            when {
                fav == null -> all + UserList(FAVORITES_ID, name, listOf(task.id))
                now -> all.map { if (it.id == FAVORITES_ID) it.copy(ids = it.ids + task.id) else it }
                else -> all.map { if (it.id == FAVORITES_ID) it.copy(ids = it.ids - task.id) else it }
            }
        }
        save()
        return now
    }

    fun create(name: String, items: List<DownloadTask> = emptyList()): String {
        val l = UserList(UUID.randomUUID().toString(), name, items.map { it.id }.distinct())
        _lists.update { it + l }
        save()
        return LIST + l.id
    }

    private fun save() {
        if (::file.isInitialized) saves.trySend(Unit)
    }
}
