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

/** One voice pack offered by gamereader.pl. */
data class CatalogPack(
    val id: String, val name: String, val version: String, val author: String, val description: String,
    val url: String, val size: Long, val cover: String?, val requirements: List<Requirement>, val publishedAt: String,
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
        val c = URL(ADDRESS).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val text = c.inputStream.reader().use { it.readText() }
            val packs = try { parse(text) } catch (e: RuntimeException) { throw IOException("Unexpected catalogue", e) }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
            return packs
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** See docs/schemas in the GameReader repository. */
        private const val ADDRESS = "https://voicepack.gamereader.pl/index.json"

        fun parse(text: String): List<CatalogPack> {
            fun JsonObject.text(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            return JsonParser.parseString(text).asJsonObject.getAsJsonArray("voice_packs").map { it.asJsonObject }
                .filter { it.text("download_url").startsWith("https://") && it.text("id").matches(Regex("[0-9a-zA-Z-]{1,64}")) }
                .map { p ->
                    CatalogPack(
                        p.text("id"), p.text("name"), p.text("version"), p.text("author"), p.text("description"),
                        p.text("download_url"), p.get("file_size_bytes").asLong,
                        p.text("cover_url").takeIf { it.startsWith("https://") },
                        p.getAsJsonArray("requirements")?.map { it.asJsonObject }?.map { r ->
                            Requirement(r.text("name"), r.text("description"), r.text("url").takeIf { it.startsWith("https://") })
                        }.orEmpty(),
                        p.text("published_at"),
                    )
                }.sortedBy { it.name.lowercase() }
        }
    }
}
