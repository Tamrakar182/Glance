package com.manjul.glance.integration.cashew

import com.manjul.glance.feature.pocket.Amount
import com.manjul.glance.feature.pocket.Draft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLDecoder
import java.net.URLEncoder

class CashewLinkTest {
    @Test fun expensesAreNegative() =
        assertEquals(listOf("amount" to "-215.50"), CashewLink.parameters(Draft(Amount("215.5"))))

    @Test fun nothingIsBuiltWithoutAnAmount() {
        assertNull(CashewLink.parameters(Draft(category = "Food")))
        assertNull(CashewLink.parameters(Draft(Amount("0.00"))))
    }

    @Test fun sendsOnlyWhatWasChosen() = assertEquals(
        listOf("amount" to "-80", "category" to "Food", "account" to "Cash", "title" to "Chiya"),
        CashewLink.parameters(Draft(Amount("80"), "Food", "Cash", " Chiya ")),
    )

    @Test fun textSurvivesCashewDecodingTwice() {
        for (title in listOf("50% off", "Tea & snacks", "a=b?c#d", "100%25", "नेपाली चिया", "1+1")) {
            val value = CashewLink.parameters(Draft(Amount("1"), title = title))!!.last().second
            val inLink = URLEncoder.encode(value, "UTF-8")
            val once = URLDecoder.decode(inLink, "UTF-8")
            // Dart's decodeComponent leaves '+' alone, unlike URLDecoder.
            val twice = URLDecoder.decode(once.replace("+", "%2B"), "UTF-8")
            assertEquals(title, twice)
        }
    }
}
