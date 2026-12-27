package np.com.manjultamrakar.glance.feature.pocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmountTest {
    private fun type(keys: String) = keys.fold(Amount()) { amount, key -> amount.press(key) }

    @Test fun countsInMinorUnits() {
        assertEquals(21500, type("215").minor)
        assertEquals(21550, type("215.5").minor)
        assertEquals(7, type(".07").minor)
        assertEquals(0, Amount().minor)
    }

    @Test fun ignoresImpossibleKeys() {
        assertEquals("1.23", type("1..2345").typed)
        assertEquals("5", type("005").typed)
        assertEquals("0.", type(".").typed)
        assertEquals("123456789", type("1234567891").typed)
        assertEquals("1", type("1x").typed)
    }

    @Test fun backspaceUndoesOneKeyAndStopsAtEmpty() {
        assertEquals("1.", type("1.2").backspace().typed)
        assertEquals("", Amount().backspace().typed)
    }

    @Test fun groupsByCurrency() {
        assertEquals("12,34,567.5", type("1234567.5").display("NPR"))
        assertEquals("1,234,567", type("1234567").display("USD"))
        assertEquals("999", type("999").display("NPR"))
        assertEquals("1,000", type("1000").display("NPR"))
        assertEquals("0", Amount().display("NPR"))
    }

    @Test fun decimalIsExact() {
        assertEquals("215", type("215.").decimal())
        assertEquals("0.10", type("0.1").decimal())
        assertEquals("999999999.99", type("999999999.99").decimal())
    }

    @Test fun parseRejectsAnythingElse() {
        assertEquals("12.5", Amount.parse("12.5")?.typed)
        for (bad in listOf("-5", "1e3", "1,000", "1.234", "1234567890", " 5")) assertNull(bad, Amount.parse(bad))
    }

    @Test fun draftSurvivesStorage() {
        val draft = Draft(type("215.5"), "Transport", "eSewa", "Yango \"late\"", handedOver = true)
        assertEquals(draft, Draft.fromJson(draft.toJson()))
        assertEquals(Draft(), Draft.fromJson(Draft().toJson()))
        assertNull(Draft.fromJson("{}"))
        assertNull(Draft.fromJson("""{"amount":"-3"}"""))
    }

    @Test fun presetKeepsTheTypedAmountUnlessItHasItsOwn() {
        val typed = Draft(type("80"))
        assertEquals("80", Preset("Chiya", "Food").applyTo(typed).amount.typed)
        assertEquals("30", Preset("Chiya", "Food", "30").applyTo(typed).amount.typed)
        assertTrue(Preset("Chiya", "Food").applyTo(typed).category == "Food")
    }
}
