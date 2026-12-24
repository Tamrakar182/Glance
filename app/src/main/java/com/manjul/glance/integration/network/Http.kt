package com.manjul.glance.integration.network

import android.net.TrafficStats
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpFailure(val status: Int) : IOException("HTTP $status")

/** Small HTTPS requests for the optional sections. Call from the network thread only. */
object Http {
    private const val TIMEOUT_MS = 10_000
    private const val MAX_BYTES = 2 shl 20
    private const val TRAFFIC_TAG = 0x47

    fun request(url: String, headers: Map<String, String> = emptyMap(), body: String? = null): String {
        require(url.startsWith("https://"))
        TrafficStats.setThreadStatsTag(TRAFFIC_TAG)
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // A redirect could carry the Authorization header to another host.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "Android")
            for ((name, value) in headers) connection.setRequestProperty(name, value)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            if (status != 200) throw HttpFailure(status)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            connection.inputStream.use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    if (out.size() > MAX_BYTES) throw IOException("Response is too large")
                }
            }
            return out.toString("UTF-8")
        } finally {
            connection.disconnect()
            TrafficStats.clearThreadStatsTag()
        }
    }
}
