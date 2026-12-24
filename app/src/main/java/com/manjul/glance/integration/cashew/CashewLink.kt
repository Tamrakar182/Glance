package com.manjul.glance.integration.cashew

import com.manjul.glance.feature.pocket.Draft

/** The query Cashew understands, verified against its source. See docs/INTEGRATIONS.md. */
object CashewLink {
    const val PACKAGE = "com.budget.tracker_app"
    const val HOST = "cashewapp.web.app"
    const val FORM_PATH = "addTransactionRoute"
    const val INSTANT_PATH = "addTransaction"

    /** Null if there is no expense to send. */
    fun parameters(draft: Draft): List<Pair<String, String>>? {
        if (draft.amount.isZero) return null
        return buildList {
            add("amount" to "-" + draft.amount.decimal()) // Negative is an expense, positive is income.
            draft.category?.let { add("category" to escape(it)) }
            draft.account?.let { add("account" to escape(it)) }
            if (draft.title.isNotBlank()) add("title" to escape(draft.title.trim()))
        }
    }

    /** Cashew decodes each value twice, so a literal percent sign has to survive the first pass. */
    private fun escape(value: String) = value.replace("%", "%25")
}
