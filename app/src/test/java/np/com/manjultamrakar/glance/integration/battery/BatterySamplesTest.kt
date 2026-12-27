package np.com.manjultamrakar.glance.integration.battery

import org.junit.Assert.assertEquals
import org.junit.Test

class BatterySamplesTest {
    private val hour = 3_600_000L
    private fun s(time: Long, percent: Int) = BatterySample(time, percent)

    @Test fun thinsOutFrequentReadings() =
        assertEquals(listOf(s(hour, 80)), BatterySamples.add(listOf(s(hour, 80)), s(hour + 60_000, 79)))

    @Test fun keepsOneDay() = assertEquals(
        listOf(s(10 * hour, 70), s(30 * hour, 60)), BatterySamples.add(listOf(s(hour, 80), s(10 * hour, 70)), s(30 * hour, 60)),
    )

    @Test fun survivesTheClockMovingBack() =
        assertEquals(listOf(s(hour, 50)), BatterySamples.add(listOf(s(9 * hour, 80)), s(hour, 50)))

    @Test fun roundTripsAndSkipsDamage() {
        val samples = listOf(s(1, 50), s(2, 49))
        assertEquals(samples, BatterySamples.decode(BatterySamples.encode(samples)))
        assertEquals(listOf(s(2, 49)), BatterySamples.decode("x:1,2:49,3:400,"))
    }
}
