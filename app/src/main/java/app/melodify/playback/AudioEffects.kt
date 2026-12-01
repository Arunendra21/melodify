package app.melodify.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import app.melodify.AppSettings

/** System equalizer and bass boost on the player's audio session. Settings are saved and re-applied. */
class AudioEffects(private val settings: AppSettings) {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null

    val available get() = eq != null

    fun attach(sessionId: Int) {
        release()
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        apply()
    }

    fun release() {
        eq?.release(); bass?.release()
        eq = null; bass = null
    }

    fun bandCount(): Int = eq?.numberOfBands?.toInt() ?: 0
    fun levelRange(): IntRange = eq?.bandLevelRange?.let { it[0].toInt()..it[1].toInt() } ?: (-1500..1500)
    fun centerHz(band: Int): Int = (eq?.getCenterFreq(band.toShort()) ?: 0) / 1000
    fun presets(): List<String> = eq?.let { e -> (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) } }.orEmpty()

    fun levels(): List<Int> = settings.eqBands.value.split(',').mapNotNull { it.trim().toIntOrNull() }

    fun setEnabled(on: Boolean) { settings.eqEnabled.value = on; apply() }

    fun usePreset(index: Int) {
        val e = eq ?: return
        e.usePreset(index.toShort())
        settings.eqPreset.value = index
        settings.eqBands.value = (0 until e.numberOfBands).joinToString(",") { e.getBandLevel(it.toShort()).toString() }
        apply()
    }

    fun setBand(band: Int, level: Int) {
        val n = bandCount()
        val current = levels().let { if (it.size == n) it.toMutableList() else MutableList(n) { 0 } }
        if (band in 0 until n) current[band] = level
        settings.eqPreset.value = -1
        settings.eqBands.value = current.joinToString(",")
        apply()
    }

    fun setBass(strength: Int) { settings.bassBoost.value = strength.coerceIn(0, 1000); apply() }

    private fun apply() {
        val on = settings.eqEnabled.value
        eq?.let { e ->
            runCatching {
                e.enabled = on
                levels().forEachIndexed { i, l -> if (i < e.numberOfBands) e.setBandLevel(i.toShort(), l.toShort()) }
            }
        }
        bass?.let { b -> runCatching { b.enabled = on && settings.bassBoost.value > 0; if (b.strengthSupported) b.setStrength(settings.bassBoost.value.toShort()) } }
    }
}
