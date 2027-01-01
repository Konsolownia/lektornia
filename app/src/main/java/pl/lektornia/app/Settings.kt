package pl.lektornia.app

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.lektornia.app.core.Box

enum class Quality(val label: String, val resolution: Int) { SMOOTH("540p", 2), BALANCED("720p", 3), SHARP("1080p", 4) }

data class Options(
    /** Percent. Above 100 the voice is amplified. */
    val voiceVolume: Int = 100,
    val voiceSpeed: Float = 1f,
    val quality: Quality = Quality.SHARP,
    /** Return by itself when the console drops the phone in the middle of a game. */
    val reconnect: Boolean = true,
    val wifiOnly: Boolean = true,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val options: StateFlow<Options> = state
    val now: Options get() = state.value

    fun update(change: (Options) -> Options) {
        val o = change(state.value)
        state.value = o
        prefs.edit {
            putInt("voiceVolume", o.voiceVolume)
            putFloat("voiceSpeed", o.voiceSpeed)
            putString("quality", o.quality.name)
            putBoolean("reconnect", o.reconnect)
            putBoolean("wifiOnly", o.wifiOnly)
        }
    }

    /** The reading area the user set for one pack, in fractions of the game picture. */
    fun region(packId: String): Box? = prefs.getString("region-$packId", null)
        ?.split(';')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }?.let { Box(it[0], it[1], it[2], it[3]) }

    fun setRegion(packId: String, box: Box?) =
        prefs.edit { putString("region-$packId", box?.run { "$left;$top;$right;$bottom" }) }

    private fun load(): Options {
        val d = Options()
        return Options(
            prefs.getInt("voiceVolume", d.voiceVolume), prefs.getFloat("voiceSpeed", d.voiceSpeed),
            Quality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: d.quality,
            prefs.getBoolean("reconnect", d.reconnect), prefs.getBoolean("wifiOnly", d.wifiOnly),
        )
    }
}
