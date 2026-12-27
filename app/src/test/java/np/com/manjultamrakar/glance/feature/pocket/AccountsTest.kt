package np.com.manjultamrakar.glance.feature.pocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountsTest {
    private val accounts = listOf("Cash", "Bank", "eSewa", "IME Pay", "NMB Bank", "")

    @Test fun findsTheAccountInTheAppName() {
        assertEquals("eSewa", Accounts.matching("esewa - Mobile Wallet", accounts))
        assertEquals("IME Pay", Accounts.matching("IMEPay", accounts))
    }

    @Test fun theLongestNameWins() = assertEquals("NMB Bank", Accounts.matching("NMB Bank Mobile", accounts))

    @Test fun partsOfWordsDoNotCount() {
        assertNull(Accounts.matching("Cashew", accounts))
        assertNull(Accounts.matching("Khalti", accounts))
        assertNull(Accounts.matching("", accounts))
    }
}
