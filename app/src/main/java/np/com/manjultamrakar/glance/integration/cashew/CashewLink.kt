package np.com.manjultamrakar.glance.integration.cashew

import np.com.manjultamrakar.glance.feature.pocket.Draft

object CashewLink {
    const val PACKAGE = "com.budget.tracker_app"
    const val HOST = "cashewapp.web.app"
    const val FORM_PATH = "addTransactionRoute"
    const val INSTANT_PATH = "addTransaction"

    fun parameters(draft: Draft): List<Pair<String, String>>? {
        if (draft.amount.isZero) return null
        return buildList {
            add("amount" to "-" + draft.amount.decimal())
            draft.category?.let { add("category" to escape(it)) }
            draft.account?.let { add("account" to escape(it)) }
            if (draft.title.isNotBlank()) add("title" to escape(draft.title.trim()))
        }
    }

    private fun escape(value: String) = value.replace("%", "%25")
}
