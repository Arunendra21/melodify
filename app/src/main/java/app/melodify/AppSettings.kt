package app.melodify

import android.content.Context
import android.content.SharedPreferences
import app.melodify.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** App preferences, observable from Compose. Backed by SharedPreferences. */
class AppSettings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("melodify", Context.MODE_PRIVATE)

    inner class Pref<T>(private val key: String, default: T, private val read: (SharedPreferences, String, T) -> T,
                        private val write: (SharedPreferences.Editor, String, T) -> Unit) {
        private val state = MutableStateFlow(read(prefs, key, default))
        val flow: StateFlow<T> = state.asStateFlow()
        var value: T
            get() = state.value
            set(v) { state.value = v; prefs.edit().also { write(it, key, v) }.apply() }
    }

    private fun bool(k: String, d: Boolean) = Pref(k, d, { p, key, def -> p.getBoolean(key, def) }, { e, key, v -> e.putBoolean(key, v) })
    private fun int(k: String, d: Int) = Pref(k, d, { p, key, def -> p.getInt(key, def) }, { e, key, v -> e.putInt(key, v) })
    private fun long(k: String, d: Long) = Pref(k, d, { p, key, def -> p.getLong(key, def) }, { e, key, v -> e.putLong(key, v) })
    private fun string(k: String, d: String) = Pref(k, d, { p, key, def -> p.getString(key, def) ?: def }, { e, key, v -> e.putString(key, v) })

    val themeMode = Pref("themeMode", ThemeMode.SYSTEM,
        { p, k, d -> runCatching { ThemeMode.valueOf(p.getString(k, d.name)!!) }.getOrDefault(d) },
        { e, k, v -> e.putString(k, v.name) })
    val pureBlack = bool("pureBlack", false)
    val dynamicColor = bool("dynamicColor", false)

    val onboardingDone = bool("onboardingDone", false)

    /** 0 = data saver, 1 = normal, 2 = high */
    val audioQuality = int("audioQuality", 2)
    val normalizeVolume = bool("normalizeVolume", true)
    val cacheSizeMb = int("cacheSizeMb", 512)
    val skipSilence = bool("skipSilence", false)
    val resumeOnStart = bool("resumeOnStart", true)

    val searchHistoryEnabled = bool("searchHistory", true)
    val listeningHistoryEnabled = bool("listeningHistory", true)
    val contentRegion = string("contentRegion", "IN")

    val autoplayRadio = bool("autoplayRadio", true)
    val eqEnabled = bool("eqEnabled", false)
    val eqPreset = int("eqPreset", -1)
    val eqBands = string("eqBands", "")
    val bassBoost = int("bassBoost", 0)

    /** Spotify import defaults ("presets"). */
    val importLiked = bool("importLiked", true)
    val importAllPlaylists = bool("importAllPlaylists", true)
    val autoAcceptPossible = bool("autoAcceptPossible", false)
    val scheduledSyncDays = int("scheduledSyncDays", 0)
    val lastSpotifySync = long("lastSpotifySync", 0L)

    /** True when the user asked for re-sync reminders and the last Spotify transfer is older than that. */
    fun resyncDue(now: Long = System.currentTimeMillis()): Boolean {
        val days = scheduledSyncDays.value
        val last = lastSpotifySync.value
        return days > 0 && last > 0 && now - last >= days * 86_400_000L
    }
}
