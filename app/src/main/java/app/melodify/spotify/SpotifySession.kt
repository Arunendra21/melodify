package app.melodify.spotify

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/** The current Spotify login: an access token in memory only, plus query versions seen during login. */
object SpotifySession {
    @Volatile var token: String? = null
    @Volatile var username: String? = null
    @Volatile var viaMeld: Boolean = false
    val capturedHashes = ConcurrentHashMap<String, String>()

    fun signOut() { token = null; username = null; viaMeld = false; capturedHashes.clear() }

    data class MeldLogin(val spDc: String?, val accessToken: String?, val username: String?)

    /** Reads the Spotify login Meld keeps in its settings file inside a Meld backup. */
    fun meldLogin(backup: File): MeldLogin? = runCatching {
        ZipFile(backup).use { z ->
            val e = z.getEntry("settings.preferences_pb") ?: return null
            val prefs = PrefsProto.strings(z.getInputStream(e).use { it.readBytes() })
            MeldLogin(prefs["spotifySpDc"]?.ifBlank { null }, prefs["spotifyAccessToken"]?.ifBlank { null }, prefs["spotifyUsername"]?.ifBlank { null })
                .takeIf { it.spDc != null || it.accessToken != null }
        }
    }.getOrNull()

    /** Signs in with a Meld login: a fresh token from the cookie, or Meld's stored token as a fallback. */
    fun signInWithMeld(login: MeldLogin): Boolean {
        val t = login.spDc?.let { runCatching { Spotify.tokenFromCookie(it) }.getOrNull() } ?: login.accessToken ?: return false
        token = t; username = login.username; viaMeld = true
        return true
    }
}
