package np.com.manjultamrakar.glance

import androidx.test.ext.junit.runners.AndroidJUnit4
import np.com.manjultamrakar.glance.integration.battery.BluetoothBatteries
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BluetoothBatteriesTest {
    @Test fun androidStillSharesConnectionAndBatteryLevel() = assertTrue(BluetoothBatteries.isReadable())
}
