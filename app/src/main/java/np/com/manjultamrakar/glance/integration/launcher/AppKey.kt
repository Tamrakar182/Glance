package np.com.manjultamrakar.glance.integration.launcher

data class AppKey(val packageName: String, val className: String, val userSerial: Long) {

    fun encode(): String = "$packageName/$className#$userSerial"

    companion object {
        fun parse(text: String): AppKey? {
            val slash = text.indexOf('/')
            val hash = text.lastIndexOf('#')
            if (slash <= 0 || hash <= slash + 1) return null
            val serial = text.substring(hash + 1).toLongOrNull() ?: return null
            return AppKey(text.substring(0, slash), text.substring(slash + 1, hash), serial)
        }
    }
}
