package com.manjul.glance.feature.pocket

import org.json.JSONException
import org.json.JSONObject

/** An expense that has not been confirmed as saved. It outlives the process until the user settles it. */
data class Draft(
    val amount: Amount = Amount(),
    val category: String? = null,
    val account: String? = null,
    val title: String = "",
    /** Cashew has been opened with this expense, and it is unknown whether it was saved there. */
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

/** A frequent expense. The amount is optional because most of them vary. */
data class Preset(val name: String, val category: String?, val amount: String = "") {
    fun applyTo(draft: Draft): Draft = draft.copy(
        title = name,
        category = category ?: draft.category,
        amount = Amount.parse(amount)?.takeIf { !it.isZero } ?: draft.amount,
    )
}
