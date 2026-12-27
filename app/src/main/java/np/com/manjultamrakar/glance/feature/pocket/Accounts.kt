package np.com.manjultamrakar.glance.feature.pocket

object Accounts {
    private val SEPARATORS = Regex("""[^\p{L}\p{M}\p{N}]+""")

    fun matching(appName: String, accounts: List<String>): String? {
        val app = words(appName)
        return accounts.filter { name ->
            val account = words(name)
            account.isNotEmpty() && (app.windowed(account.size).any { it == account } || account.joinToString("") == app.joinToString(""))
        }.maxByOrNull { it.length }
    }

    private fun words(text: String) = text.lowercase().split(SEPARATORS).filter { it.isNotEmpty() }
}
