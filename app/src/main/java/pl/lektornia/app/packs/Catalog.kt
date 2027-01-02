package pl.lektornia.app.packs

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Requirement(val name: String, val text: String, val url: String?)

/** One voice pack. [url] is where GameReader keeps the file; [backup] is our copy of it, which only our own list names. */
data class CatalogPack(
    val id: String, val name: String, val version: String, val author: String, val description: String,
    val url: String, val size: Long, val cover: String?, val requirements: List<Requirement>, val publishedAt: String,
    val backup: String? = null,
)

/** The public list of packs, kept on the phone so that the library also opens offline. */
class Catalog(private val scope: CoroutineScope, private val file: File) {
    private val _packs = MutableStateFlow<List<CatalogPack>>(emptyList())
    val packs: StateFlow<List<CatalogPack>> = _packs
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed
    private var loading = false

    init {
        scope.launch {
            val old = withContext(Dispatchers.IO) { if (file.exists()) runCatching { parse(file.readText()) }.getOrNull() else null }
            if (old != null && _packs.value.isEmpty()) _packs.value = old
        }
        refresh()
    }

    fun refresh() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                _packs.value = withContext(Dispatchers.IO) { download() }
                _failed.value = false
            } catch (_: IOException) {
                _failed.value = true
            } finally {
                loading = false
            }
        }
    }

    private fun download(): List<CatalogPack> {
        val (text, packs) = try { fetch(GAMEREADER) } catch (_: IOException) { fetch(OURS) }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(file)
        return packs
    }

    /** The same pack on our server, for when GameReader's copy cannot be downloaded. */
    suspend fun backupOf(pack: CatalogPack): CatalogPack? = withContext(Dispatchers.IO) {
        // The list is asked for now, because a path on our server goes away some days after the pack is updated.
        val known = try { fetch(OURS).second.firstOrNull { it.id == pack.id } } catch (_: IOException) { pack }
        known?.backup?.let { known.copy(url = it, backup = null) }
    }

    private fun fetch(address: String): Pair<String, List<CatalogPack>> {
        val c = URL(address).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val text = c.inputStream.reader().use { it.readText() }
            val packs = try { parse(text) } catch (e: RuntimeException) { throw IOException("Unexpected catalogue", e) }
            if (packs.isEmpty()) throw IOException("Empty catalogue")
            return text to packs
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** The format is in docs/schemas in the GameReader repository. */
        private const val GAMEREADER = "https://voicepack.gamereader.pl/index.json"
        private const val OUR_SERVER = "https://lektornia.mixidthesilly.dev/"
        /** Our copy of the list and the packs, see server/. */
        private const val OURS = OUR_SERVER + "index.json"

        fun isBackup(pack: CatalogPack) = pack.url.startsWith(OUR_SERVER)

        fun parse(text: String): List<CatalogPack> {
            fun JsonObject.text(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            return JsonParser.parseString(text).asJsonObject.getAsJsonArray("voice_packs").map { it.asJsonObject }
                .filter { it.text("download_url").startsWith("https://") && it.text("id").matches(Regex("[0-9a-zA-Z-]{1,64}")) }
                .map { p ->
                    val origin = p.text("origin_url").takeIf { it.startsWith("https://") }
                    CatalogPack(
                        p.text("id"), p.text("name"), p.text("version"), p.text("author"), p.text("description"),
                        origin ?: p.text("download_url"), p.get("file_size_bytes").asLong,
                        p.text("cover_url").takeIf { it.startsWith("https://") },
                        p.getAsJsonArray("requirements")?.map { it.asJsonObject }?.map { r ->
                            Requirement(r.text("name"), r.text("description"), r.text("url").takeIf { it.startsWith("https://") })
                        }.orEmpty(),
                        p.text("published_at"),
                        p.text("download_url").takeIf { origin != null },
                    )
                }.sortedBy { it.name.lowercase() }
        }
    }
}
