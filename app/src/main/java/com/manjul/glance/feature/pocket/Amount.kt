package com.manjul.glance.feature.pocket

/** A money amount as typed on the keypad. Text and integer minor units only; never floating point. */
data class Amount(val typed: String = "") {

    /** Hundredths of the currency unit. */
    val minor: Long
        get() {
            val whole = typed.substringBefore('.').ifEmpty { "0" }.toLong()
            val cents = typed.substringAfter('.', "").padEnd(2, '0').toLong()
            return whole * 100 + cents
        }

    val isZero: Boolean get() = minor == 0L

    fun press(key: Char): Amount = when {
        key == '.' -> if ('.' in typed) this else Amount(typed.ifEmpty { "0" } + ".")
        key !in '0'..'9' -> this
        '.' in typed -> if (typed.substringAfter('.').length >= 2) this else Amount(typed + key)
        typed == "0" -> Amount(key.toString())
        typed.length >= MAX_WHOLE_DIGITS -> this
        else -> Amount(typed + key)
    }

    fun backspace(): Amount = Amount(typed.dropLast(1))

    /** As typed, with separators: lakh grouping for South Asian currencies, thousands otherwise. */
    fun display(currency: String): String {
        val whole = group(typed.substringBefore('.').ifEmpty { "0" }, currency in LAKH_CURRENCIES)
        return if ('.' in typed) whole + "." + typed.substringAfter('.') else whole
    }

    /** Plain decimal for a link: "215" or "215.50". */
    fun decimal(): String {
        val cents = minor % 100
        return if (cents == 0L) "${minor / 100}" else "${minor / 100}.${cents.toString().padStart(2, '0')}"
    }

    companion object {
        const val MAX_WHOLE_DIGITS = 9
        private val LAKH_CURRENCIES = setOf("NPR", "INR", "PKR", "BDT", "LKR")
        private val VALID = Regex("""\d{1,9}(\.\d{0,2})?|""")

        /** Reads a stored or typed amount; null if it is not one. */
        fun parse(text: String): Amount? = if (VALID.matches(text)) text.fold(Amount()) { a, c -> a.press(c) } else null

        private fun group(digits: String, lakh: Boolean): String {
            if (digits.length <= 3) return digits
            val head = digits.dropLast(3)
            val step = if (lakh) 2 else 3
            return head.reversed().chunked(step).joinToString(",").reversed() + "," + digits.takeLast(3)
        }
    }
}
