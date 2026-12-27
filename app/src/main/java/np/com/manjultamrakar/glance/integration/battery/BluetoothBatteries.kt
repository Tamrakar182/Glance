package np.com.manjultamrakar.glance.integration.battery

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executor
import np.com.manjultamrakar.glance.core.diagnostics.Diagnostics

class BluetoothBattery(val name: String, val percent: Int?)

class BluetoothBatteries(private val context: Context, private val io: Executor) {
    private val main = Handler(Looper.getMainLooper())
    private var busy = false
    var devices: List<BluetoothBattery> = emptyList()
        private set
    var onChange: () -> Unit = {}

    val isPermitted: Boolean
        get() = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun refresh() {
        if (busy || !isPermitted) return
        busy = true
        io.execute {
            val found = read()
            main.post {
                busy = false
                val changed = found.map { it.name to it.percent } != devices.map { it.name to it.percent }
                devices = found
                if (changed) onChange()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun read(): List<BluetoothBattery> = try {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        adapter?.bondedDevices.orEmpty().filter(::isConnected).map { device ->
            val alias = if (Build.VERSION.SDK_INT >= 30) device.alias else null
            BluetoothBattery(alias ?: device.name ?: "Bluetooth device", percentOf(device))
        }.sortedBy { it.name.lowercase() }
    } catch (e: SecurityException) {
        Log.w("Glance", "Bluetooth access was refused")
        Diagnostics.problem("bluetooth.read", e)
        emptyList()
    } catch (e: ReflectiveOperationException) {
        Log.w("Glance", "This Android version doesn't share Bluetooth batteries", e)
        Diagnostics.problem("bluetooth.read", e)
        emptyList()
    }

    private fun isConnected(device: BluetoothDevice) = CONNECTED.invoke(device) == true

    private fun percentOf(device: BluetoothDevice) = (LEVEL.invoke(device) as? Int)?.takeIf { it in 0..100 }

    companion object {
        private val CONNECTED by lazy { BluetoothDevice::class.java.getMethod("isConnected") }
        private val LEVEL by lazy { BluetoothDevice::class.java.getMethod("getBatteryLevel") }

        fun isReadable(): Boolean = try {
            CONNECTED.returnType == Boolean::class.javaPrimitiveType && LEVEL.returnType == Int::class.javaPrimitiveType
        } catch (_: ReflectiveOperationException) {
            false
        }
    }
}
