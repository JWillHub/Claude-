package io.github.jwillhub.gallery

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { Photos, Albums, Search, Shared }
enum class Filter { All, Videos, Favorites, Screenshots }
enum class ViewerMode { Normal, Bin, Hidden }
enum class Tool(val label: String) { Adjust("Adjust"), Filters("Filters"), Crop("Crop") }

sealed interface Route {
    data class Album(val bucketId: Long, val name: String) : Route
    data object Hidden : Route
    data object Bin : Route
    data object Duplicates : Route
    data object LargeVideos : Route
    data class Viewer(val items: List<Media>, val start: Int, val mode: ViewerMode = ViewerMode.Normal) : Route
    data class Editor(val item: Media, val tool: Tool) : Route
}

data class AlbumInfo(val id: Long, val name: String, val count: Int, val cover: Media, val latest: Long)

/** A system box (move to trash, restore, delete forever) waiting to be shown, and what to do once the person says yes. */
class PendingAction(val sender: IntentSender, val onDone: () -> Unit)

const val LARGE_VIDEO = 50_000_000L

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val prefs = Prefs(app)

    var all by mutableStateOf<List<Media>>(emptyList()); private set
    var trashed by mutableStateOf<List<Media>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var favorites by mutableStateOf(prefs.favorites()); private set
    var hidden by mutableStateOf(prefs.hidden()); private set
    var shareLog by mutableStateOf(prefs.shares()); private set
    var duplicates by mutableStateOf<List<List<Media>>?>(null); private set
    var checkingDuplicates by mutableStateOf(false); private set

    var tab by mutableStateOf(Tab.Photos)
    var filter by mutableStateOf(Filter.All)
    var query by mutableStateOf("")
    var selection by mutableStateOf<Set<Long>>(emptySet())
    var hiddenUnlocked by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var pending by mutableStateOf<PendingAction?>(null)
    val stack = mutableStateListOf<Route>()

    /** Where each visible grid photo sits on screen (not saved), for the grow-into-the-viewer move. */
    val tileBounds = HashMap<Long, androidx.compose.ui.geometry.Rect>()

    val visible by derivedStateOf { val h = hidden; if (h.isEmpty()) all else all.filter { it.id !in h } }
    val hiddenItems by derivedStateOf { val h = hidden; all.filter { it.id in h } }
    private val byId by derivedStateOf { all.associateBy { it.id } }

    val photos by derivedStateOf {
        val f = favorites
        when (filter) {
            Filter.All -> visible
            Filter.Videos -> visible.filter { it.isVideo }
            Filter.Favorites -> visible.filter { it.id in f }
            Filter.Screenshots -> visible.filter { isScreenshot(it) }
        }
    }

    val albums by derivedStateOf {
        visible.groupBy { it.bucketId }.map { (id, l) ->
            AlbumInfo(id, l.first().bucket.ifBlank { "Other" }, l.size, l.first(), l.first().taken)
        }.sortedWith(compareBy<AlbumInfo> { albumRank(it.name) }.thenByDescending { it.latest })
    }

    val largeVideos by derivedStateOf { visible.filter { it.isVideo && it.size >= LARGE_VIDEO }.sortedByDescending { it.size } }
    val received by derivedStateOf { visible.filter { isReceived(it) } }
    val sharedByMe by derivedStateOf {
        val h = hidden; val map = byId
        shareLog.distinct().mapNotNull { map[it] }.filter { it.id !in h }
    }

    private val index by derivedStateOf { visible.map { it to searchText(it) } }
    val searchResults by derivedStateOf {
        val tokens = query.lowercase(Locale.US).split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) emptyList() else index.filter { (_, t) -> tokens.all { t.contains(it) } }.map { it.first }
    }

    private val monthFmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)
    val months by derivedStateOf {
        val out = LinkedHashMap<String, Int>()
        visible.forEach { val k = localDate(it.taken).format(monthFmt); out[k] = (out[k] ?: 0) + 1 }
        out.entries.map { it.key to it.value }
    }

    private fun albumRank(n: String) = when {
        n.equals("Camera", true) -> 0
        n.contains("screenshot", true) -> 1
        else -> 2
    }

    // ---------- loading ----------

    private var reloadJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) { scheduleReload() }
    }
    private var watching = false

    fun reload() {
        if (!watching) {
            try { ctx.contentResolver.registerContentObserver(Repo.watchUri, true, observer); watching = true } catch (_: Exception) {}
        }
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch { loadNow() }
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch { delay(600); loadNow() }
    }

    private suspend fun loadNow() {
        val (a, t) = withContext(Dispatchers.IO) { Repo.load(ctx, false) to Repo.load(ctx, true) }
        all = a
        trashed = t.sortedBy { if (it.expires > 0) it.expires else Long.MAX_VALUE }
        loaded = true
        val ids = a.mapTo(HashSet()) { it.id }
        duplicates = duplicates?.map { g -> g.filter { it.id in ids } }?.filter { it.size > 1 }
    }

    override fun onCleared() {
        if (watching) ctx.contentResolver.unregisterContentObserver(observer)
    }

    fun findDuplicates() {
        if (checkingDuplicates) return
        checkingDuplicates = true
        viewModelScope.launch {
            val list = visible
            duplicates = withContext(Dispatchers.IO) { Repo.duplicates(ctx, list) }
            checkingDuplicates = false
        }
    }

    // ---------- moving around ----------

    fun open(r: Route) { selection = emptySet(); stack.add(r) }

    fun openViewer(list: List<Media>, item: Media, mode: ViewerMode = ViewerMode.Normal) {
        val i = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        open(Route.Viewer(list, i, mode))
    }

    fun canGoBack() = selection.isNotEmpty() || stack.isNotEmpty() || tab != Tab.Photos

    fun back() {
        when {
            selection.isNotEmpty() -> selection = emptySet()
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            tab != Tab.Photos -> tab = Tab.Photos
        }
    }

    fun toggleSelect(id: Long) { selection = if (id in selection) selection - id else selection + id }

    fun lockHidden() {
        hiddenUnlocked = false
        val i = stack.indexOfFirst { it is Route.Hidden }
        if (i >= 0) while (stack.size > i + 1) stack.removeAt(stack.lastIndex)
    }

    // ---------- things you do to photos ----------

    fun isFavorite(m: Media) = m.id in favorites

    fun toggleFavorite(items: List<Media>) {
        if (items.isEmpty()) return
        val ids = items.map { it.id }
        favorites = if (ids.all { it in favorites }) favorites - ids.toSet() else favorites + ids
        prefs.setFavorites(favorites)
        selection = emptySet()
    }

    fun hide(items: List<Media>) {
        if (items.isEmpty()) return
        hidden = hidden + items.map { it.id }
        prefs.setHidden(hidden)
        selection = emptySet()
        message = if (items.size == 1) "Hidden. It's in Albums, under Hidden." else "Hid ${items.size} items. They're in Albums, under Hidden."
    }

    fun unhide(items: List<Media>) {
        if (items.isEmpty()) return
        hidden = hidden - items.map { it.id }.toSet()
        prefs.setHidden(hidden)
        selection = emptySet()
        message = if (items.size == 1) "Back in your photos" else "${items.size} items back in your photos"
    }

    fun share(c: Context, items: List<Media>) {
        if (items.isEmpty()) return
        val uris = ArrayList(items.map { it.uri })
        val type = when {
            items.all { !it.isVideo } -> "image/*"
            items.all { it.isVideo } -> "video/*"
            else -> "*/*"
        }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        send.type = type
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            c.startActivity(Intent.createChooser(send, null))
            shareLog = items.map { it.id } + shareLog.filter { id -> items.none { it.id == id } }
            prefs.setShares(shareLog)
            selection = emptySet()
        } catch (e: Exception) {
            message = "Couldn't open sharing"
        }
    }

    fun useAs(c: Context, m: Media) {
        try {
            val i = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(m.uri, m.mime.ifBlank { "image/*" })
                .putExtra("mimeType", m.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            c.startActivity(Intent.createChooser(i, "Use as"))
        } catch (e: Exception) { message = "No app can use this picture" }
    }

    fun openWith(c: Context, m: Media) {
        try {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, m.mime.ifBlank { if (m.isVideo) "video/*" else "image/*" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            c.startActivity(Intent.createChooser(i, "Open with"))
        } catch (e: Exception) { message = "No other app can open this" }
    }

    fun trash(items: List<Media>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        val s = try { Repo.trashSender(ctx, items, true) } catch (e: Exception) { message = "Couldn't move to the Recycle bin"; return }
        pending = PendingAction(s) {
            selection = emptySet()
            message = if (items.size == 1) "Moved to the Recycle bin" else "Moved ${items.size} items to the Recycle bin"
            dropFromDuplicates(items)
            after()
            scheduleReload()
        }
    }

    fun restore(items: List<Media>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        val s = try { Repo.trashSender(ctx, items, false) } catch (e: Exception) { message = "Couldn't restore"; return }
        pending = PendingAction(s) {
            message = if (items.size == 1) "Restored" else "Restored ${items.size} items"
            after()
            scheduleReload()
        }
    }

    fun deleteForever(items: List<Media>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        val s = try { Repo.deleteSender(ctx, items) } catch (e: Exception) { message = "Couldn't delete"; return }
        pending = PendingAction(s) {
            message = if (items.size == 1) "Deleted for good" else "Deleted ${items.size} items for good"
            after()
            scheduleReload()
        }
    }

    private fun dropFromDuplicates(items: List<Media>) {
        val ids = items.mapTo(HashSet()) { it.id }
        duplicates = duplicates?.map { g -> g.filter { it.id !in ids } }?.filter { it.size > 1 }
    }

    fun selected(): List<Media> { val s = selection; val map = byId; return s.mapNotNull { map[it] } }
}
