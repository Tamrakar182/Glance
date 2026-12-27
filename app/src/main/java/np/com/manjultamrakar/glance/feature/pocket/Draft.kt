package np.com.manjultamrakar.glance.feature.pocket

import org.json.JSONException
import org.json.JSONObject

data class Draft(
    val amount: Amount = Amount(),
    val category: String? = null,
    val account: String? = null,
    val title: String = "",
    val handedOver: Boolean = false,
) {
    val isEmpty: Boolean get() = amount.typed.isEmpty() && title.isEmpty() && category == null

    fun toJson(): String = JSONObject()
        .put("amount", amount.typed).put("category", category).put("account", account)
        .put("title", title).put("handedOver", handedOver).toString()

    companion object {
        fun fromJson(text: String): Draft? = try {
            val json = JSONObject(text)
            Amount.parse(json.getString("amount"))?.let { amount ->
                Draft(
                    amount, json.optString("category").ifEmpty { null }, json.optString("account").ifEmpty { null },
                    json.optString("title"), json.optBoolean("handedOver"),
                )
            }
        } catch (_: JSONException) {
            null
        }
    }
}

data class Preset(val name: String, val category: String?, val amount: String = "") {
    fun applyTo(draft: Draft): Draft = draft.copy(
        title = name,
        category = category ?: draft.category,
        amount = Amount.parse(amount)?.takeIf { !it.isZero } ?: draft.amount,
    )
}
