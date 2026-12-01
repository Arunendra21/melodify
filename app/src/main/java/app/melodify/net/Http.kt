package app.melodify.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/** Small HTTP client with timeouts, gzip and retries with backoff on 429 and 5xx. No third-party code. */
object Http {
    class HttpError(val code: Int, val body: String, val retryAfterSec: Long = 0) : IOException("HTTP $code")

    var sleeper: (Long) -> Unit = { Thread.sleep(it) }

    fun get(url: String, headers: Map<String, String> = emptyMap(), tries: Int = 3) = request("GET", url, null, headers, tries)
    fun post(url: String, body: String, headers: Map<String, String> = emptyMap(), tries: Int = 3) = request("POST", url, body, headers, tries)

    fun request(method: String, url: String, body: String?, headers: Map<String, String>, tries: Int = 3): String {
        var last: IOException? = null
        repeat(tries) { attempt ->
            try {
                return once(method, url, body, headers)
            } catch (e: HttpError) {
                last = e
                if (e.code != 429 && e.code < 500) throw e
                sleeper(maxOf(e.retryAfterSec * 1000, 1000L shl attempt))
            } catch (e: IOException) {
                last = e
                sleeper(1000L shl attempt)
            }
        }
        throw last ?: IOException("Request failed")
    }

    private fun once(method: String, url: String, body: String?, headers: Map<String, String>): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("Accept-Encoding", "gzip")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.let { s -> (if (c.contentEncoding == "gzip") GZIPInputStream(s) else s).bufferedReader().use { it.readText() } } ?: ""
            if (code !in 200..299) throw HttpError(code, text.take(2000), c.getHeaderField("Retry-After")?.toLongOrNull() ?: 0)
            return text
        } finally {
            c.disconnect()
        }
    }
}
