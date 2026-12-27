package np.com.manjultamrakar.glance.integration.battery

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class RemoteBattery(val name: String, val percent: Int?, val charging: Boolean, val level: Int? = null, val accessory: Boolean = false)

data class RemoteAddress(val host: String, val port: Int) {
    companion object {
        fun parse(text: String): RemoteAddress? {
            val trimmed = text.trim()
            val hasPort = trimmed.count { it == ':' } == 1
            val host = if (hasPort) trimmed.substringBefore(':') else trimmed
            val port = if (hasPort) trimmed.substringAfter(':').toIntOrNull() else BatteryLink.PORT
            if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' } || port == null || port !in 1..65535) return null
            return RemoteAddress(host, port)
        }
    }
}

object BatteryLink {
    const val PORT = 45654
    const val CODE_LENGTH = 12
    private const val MAX_BATTERIES = 20
    private const val MAX_NAME = 60

    fun cleanCode(text: String): String? =
        text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.takeIf { it.length == CODE_LENGTH }

    fun request(code: String, nonce: String) = "GLANCE1 $nonce ${sign(code, "ask\n$nonce")}\n"

    fun isGenuine(code: String, nonce: String, json: String, signature: String): Boolean =
        MessageDigest.isEqual(sign(code, "answer\n$nonce\n$json").toByteArray(), signature.toByteArray())

    fun parse(json: String): List<RemoteBattery> = decode(JSONObject(json).getJSONArray("batteries"))

    fun encode(batteries: List<RemoteBattery>) = JSONArray(
        batteries.map {
            JSONObject().put("name", it.name).put("percent", it.percent).put("level", it.level).put("charging", it.charging)
                .put("accessory", it.accessory)
        },
    )

    fun decode(array: JSONArray): List<RemoteBattery> = (0 until minOf(array.length(), MAX_BATTERIES)).map { i ->
        val item = array.getJSONObject(i)
        RemoteBattery(
            item.getString("name").take(MAX_NAME), number(item, "percent", 0..100), item.optBoolean("charging"), number(item, "level", 0..4),
            item.optBoolean("accessory"),
        )
    }

    private fun number(item: JSONObject, name: String, possible: IntRange): Int? {
        if (!item.has(name)) return null
        return item.getInt(name).also { if (it !in possible) throw JSONException("Impossible $name") }
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun sign(code: String, text: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(code.toByteArray(), "HmacSHA256"))
        hex(doFinal(text.toByteArray()))
    }
}
