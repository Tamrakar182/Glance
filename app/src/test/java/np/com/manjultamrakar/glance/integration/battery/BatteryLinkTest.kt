package np.com.manjultamrakar.glance.integration.battery

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLinkTest {
    private val code = "ABCDEFGH2345"
    private val nonce = "00112233445566778899aabbccddeeff"
    private val json = """{"batteries":[{"name":"Mac","percent":61,"charging":false}]}"""

    @Test fun codesAreReadHoweverTheyAreTyped() {
        assertEquals(code, BatteryLink.cleanCode(" abcd-efgh 2345 "))
        assertNull(BatteryLink.cleanCode("ABCD-EFGH"))
    }

    @Test fun signaturesMatchAnIndependentImplementation() {
        assertEquals("GLANCE1 $nonce 7bdee56f7cdf171632329baf1a9985f65b7efb80848dba4fb8e42b347cc5976f\n", BatteryLink.request(code, nonce))
        assertTrue(BatteryLink.isGenuine(code, nonce, json, "7f7019839f0ba33c00f08bdc8cb3095d997e44d3efb0b81f7a5a1af0d7941398"))
    }

    @Test fun changedAnswersAreRefused() {
        assertFalse(BatteryLink.isGenuine(code, nonce, json.replace("61", "62"), "7f7019839f0ba33c00f08bdc8cb3095d997e44d3efb0b81f7a5a1af0d7941398"))
        assertFalse(BatteryLink.isGenuine(code, nonce.reversed(), json, "7f7019839f0ba33c00f08bdc8cb3095d997e44d3efb0b81f7a5a1af0d7941398"))
        assertFalse(BatteryLink.isGenuine("ABCDEFGH2346", nonce, json, "7f7019839f0ba33c00f08bdc8cb3095d997e44d3efb0b81f7a5a1af0d7941398"))
    }

    @Test fun batteriesRoundTripAndImpossibleOnesAreRefused() {
        val batteries = listOf(RemoteBattery("Mac", 61, false))
        assertEquals(batteries, BatteryLink.parse(json))
        assertEquals(batteries, BatteryLink.decode(BatteryLink.encode(batteries)))
        assertThrows(JSONException::class.java) { BatteryLink.parse(json.replace("61", "161")) }
    }

    @Test fun controllersHaveALevelOrNoReading() {
        val controllers = listOf(RemoteBattery("Left controller", null, true, 4), RemoteBattery("Controller 2", null, false))
        assertEquals(controllers, BatteryLink.decode(BatteryLink.encode(controllers)))
        assertThrows(JSONException::class.java) { BatteryLink.parse("""{"batteries":[{"name":"a","level":5}]}""") }
    }

    @Test fun accessoriesBelongToTheDeviceThatReportsThem() {
        val mac = RemoteBattery("Mac", 61, false)
        val headset = RemoteBattery("Headset", 100, false, accessory = true)
        val batteries = listOf(headset, mac)
        assertEquals(batteries, BatteryLink.decode(BatteryLink.encode(batteries)))
        val device = RemoteDevice(1, "Desk", RemoteAddress("mac.local", BatteryLink.PORT), batteries, 0)
        assertEquals("Mac", device.label)
        assertEquals(listOf(headset), device.connected)
        val withoutBattery = device.copy(batteries = listOf(headset))
        assertEquals("Desk", withoutBattery.label)
        assertNull(withoutBattery.own)
        assertEquals(listOf(headset), withoutBattery.connected)
    }

    @Test fun addressesHaveAnOptionalPort() {
        assertEquals(RemoteAddress("192.168.1.5", BatteryLink.PORT), RemoteAddress.parse(" 192.168.1.5 "))
        assertEquals(RemoteAddress("mac.local", 99), RemoteAddress.parse("mac.local:99"))
        assertEquals(RemoteAddress("fe80::1", BatteryLink.PORT), RemoteAddress.parse("fe80::1"))
        for (bad in listOf("", "a b", "http://a", "a:0", "a:x")) assertNull(bad, RemoteAddress.parse(bad))
    }
}
