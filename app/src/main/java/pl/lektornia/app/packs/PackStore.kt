package pl.lektornia.app.packs

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.lektornia.app.core.LineIndex
import pl.lektornia.app.core.PackFile
import pl.lektornia.app.core.PackInfo
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** A pack that is ready to read. [source] is the zip: our own download, or a file the user picked. */
data class InstalledPack(
    val id: String, val name: String, val version: String, val cover: String?, val source: String, val size: Long, val usedAt: Long,
) {
    val isOwnFile get() = source.startsWith("file:")
}

sealed interface PackProgress {
    data class Downloading(val done: Long, val total: Long, val waiting: Boolean) : PackProgress {
        val share get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    }
    data class Preparing(val share: Float) : PackProgress
}

enum class PackProblem { NO_SPACE, DOWNLOAD, BROKEN }
data class PackFailure(val pack: String, val problem: PackProblem, val needed: Long = 0)

/** Downloads, prepares, lists and removes voice packs. */
class PackStore(
    private val context: Context, private val scope: CoroutineScope,
    private val backupOf: suspend (CatalogPack) -> CatalogPack?, private val wifiOnly: () -> Boolean,
) {
    private data class Download(val task: Long, val pack: CatalogPack, val file: String)
    private data class State(val installed: List<InstalledPack> = emptyList(), val downloads: List<Download> = emptyList())

    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val stateFile = File(context.filesDir, "packs.json")
    private val indexDir = File(context.filesDir, "index").apply { mkdirs() }
    private var state: State = try {
        Gson().fromJson(stateFile.readText(), object : TypeToken<State>() {}.type) ?: State()
    } catch (_: IOException) { State() } catch (_: com.google.gson.JsonParseException) { State() }

    private val _installed = MutableStateFlow(state.installed.filter { indexOf(it.id).exists() })
    val installed: StateFlow<List<InstalledPack>> = _installed
    private val _progress = MutableStateFlow<Map<String, PackProgress>>(emptyMap())
    val progress: StateFlow<Map<String, PackProgress>> = _progress
    private val _failures = MutableSharedFlow<PackFailure>(extraBufferCapacity = 8)
    val failures: SharedFlow<PackFailure> = _failures

    init { state.downloads.forEach { scope.launch { follow(it) } } }

    fun download(pack: CatalogPack) {
        if (pack.id in _progress.value) return
        val dir = context.getExternalFilesDir("packs")
        val needed = pack.size + SPARE
        if (dir == null || dir.usableSpace < needed) {
            _failures.tryEmit(PackFailure(pack.name, PackProblem.NO_SPACE, needed))
            return
        }
        start(pack)
    }

    private fun start(pack: CatalogPack) {
        val name = "${pack.id}-${System.currentTimeMillis()}.zip"
        val task = downloads.enqueue(
            DownloadManager.Request(pack.url.toUri())
                .setTitle(pack.name)
                .setDescription("Lektornia")
                .setAllowedOverMetered(!wifiOnly())
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(context, "packs", name),
        )
        val d = Download(task, pack, name)
        save(state.copy(downloads = state.downloads + d))
        scope.launch { follow(d) }
    }

    fun cancel(packId: String) {
        val d = state.downloads.firstOrNull { it.pack.id == packId } ?: return
        downloads.remove(d.task)
        drop(d)
    }

    fun remove(packId: String) {
        val p = state.installed.firstOrNull { it.id == packId } ?: return
        save(state.copy(installed = state.installed - p))
        deleteOwnFile(p.source)
        indexOf(packId).delete()
    }

    /** Uses a zip the user picked where it is, without making a second copy of several GB. */
    fun import(uri: Uri, catalog: List<CatalogPack>) {
        if (IMPORT in _progress.value) return
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) { /* Works until restart; opening it later reports the problem. */ }
        scope.launch {
            val size = withContext(Dispatchers.IO) { runCatching { open(uri.toString()).use { it.statSize } }.getOrDefault(0) }
            install(IMPORT, uri.toString(), size) { info -> catalog.firstOrNull { it.name == info.name } }
        }
    }

    fun markUsed(packId: String) =
        save(state.copy(installed = state.installed.map { if (it.id == packId) it.copy(usedAt = System.currentTimeMillis()) else it }))

    fun open(pack: InstalledPack): ParcelFileDescriptor = open(pack.source)
    suspend fun load(pack: InstalledPack): Pair<PackInfo, LineIndex> =
        withContext(Dispatchers.IO) { PackFile.readIndex(indexOf(pack.id)) }

    private fun indexOf(id: String) = File(indexDir, "$id.idx")

    private suspend fun follow(d: Download) {
        val id = d.pack.id
        while (state.downloads.any { it.task == d.task }) {
            var status = DownloadManager.STATUS_FAILED
            var done = 0L
            var reason = 0
            downloads.query(DownloadManager.Query().setFilterById(d.task))?.use { c ->
                if (c.moveToFirst()) {
                    status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                }
            }
            // Android would keep asking a server that does not answer for many minutes.
            val unanswered = status == DownloadManager.STATUS_PAUSED && reason == DownloadManager.PAUSED_WAITING_TO_RETRY && done == 0L
            if (unanswered && !Catalog.isBackup(d.pack)) {
                downloads.remove(d.task)
                return failed(d)
            }
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val file = File(context.getExternalFilesDir("packs"), d.file)
                    if (file.length() == d.pack.size) {
                        if (!install(id, Uri.fromFile(file).toString(), d.pack.size) { d.pack }) file.delete()
                        return drop(d)
                    }
                    file.delete()
                    return failed(d)
                }
                DownloadManager.STATUS_FAILED -> {
                    downloads.remove(d.task)
                    return failed(d)
                }
                else -> _progress.update { it + (id to PackProgress.Downloading(done, d.pack.size, status == DownloadManager.STATUS_PAUSED && reason != DownloadManager.PAUSED_WAITING_TO_RETRY)) }
            }
            delay(600)
        }
    }

    /** GameReader's server may be down while ours still works, so that one gets a try before the user hears about it. */
    private suspend fun failed(d: Download) {
        val backup = if (Catalog.isBackup(d.pack)) null else backupOf(d.pack)
        if (state.downloads.none { it.task == d.task }) return // Cancelled in the meantime.
        drop(d)
        // Our copy can be a day behind, so it may be just what the phone already has.
        if (backup != null && state.installed.none { it.id == backup.id && it.version == backup.version }) start(backup)
        else _failures.tryEmit(PackFailure(d.pack.name, PackProblem.DOWNLOAD))
    }

    private fun drop(d: Download) {
        save(state.copy(downloads = state.downloads.filter { it.task != d.task }))
        _progress.update { it - d.pack.id }
    }

    private suspend fun install(progressId: String, source: String, size: Long, match: (PackInfo) -> CatalogPack?): Boolean {
        fun progress(share: Float) = _progress.update { it + (progressId to PackProgress.Preparing(share)) }
        progress(0f)
        val tmp = File(indexDir, "$progressId.new")
        return try {
            val info = withContext(Dispatchers.IO) {
                open(source).use { fd ->
                    FileInputStream(fd.fileDescriptor).channel.use { PackFile.buildIndex(it, tmp, ::progress) }
                }
            }
            val known = match(info)
            val id = known?.id ?: ("file-" + info.name.hashCode().toUInt().toString(16))
            val old = state.installed.firstOrNull { it.id == id }
            tmp.copyTo(indexOf(id), overwrite = true)
            save(
                state.copy(
                    installed = state.installed.filter { it.id != id } + InstalledPack(
                        id, known?.name ?: info.name, known?.version ?: info.version, known?.cover, source, size, System.currentTimeMillis(),
                    ),
                ),
            )
            if (old != null && old.source != source) deleteOwnFile(old.source)
            true
        } catch (_: Exception) { // A damaged file can fail in many ways; the user needs to know only that it is damaged.
            _failures.tryEmit(PackFailure(state.downloads.firstOrNull { it.pack.id == progressId }?.pack?.name.orEmpty(), PackProblem.BROKEN))
            false
        } finally {
            tmp.delete()
            _progress.update { it - progressId }
        }
    }

    private fun open(source: String): ParcelFileDescriptor {
        val uri = source.toUri()
        return if (uri.scheme == "file") ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
        else context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("Cannot open the file")
    }

    /** Never touches a file the user picked. */
    private fun deleteOwnFile(source: String) {
        source.toUri().takeIf { it.scheme == "file" }?.path?.let { File(it).delete() }
    }

    private fun save(new: State) {
        state = new
        val tmp = File(stateFile.path + ".tmp")
        tmp.writeText(Gson().toJson(new))
        tmp.renameTo(stateFile)
        _installed.value = new.installed
    }

    companion object {
        const val IMPORT = "import"
        private const val SPARE = 200_000_000L
    }
}
