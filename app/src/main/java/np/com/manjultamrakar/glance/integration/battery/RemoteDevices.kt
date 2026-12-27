package np.com.manjultamrakar.glance.integration.battery

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import np.com.manjultamrakar.glance.core.diagnostics.Diagnostics
import np.com.manjultamrakar.glance.integration.github.TokenStore
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class RemoteDevice(
    val id: Int,
    val service: String?,
    val address: RemoteAddress,
    val batteries: List<RemoteBattery>,
    val readAt: Long,
) {
    val own: RemoteBattery? get() = batteries.firstOrNull { !it.accessory }
    val connected: List<RemoteBattery> get() = own.let { own -> batteries.filter { it !== own } }
    val label: String get() = own?.name ?: service ?: address.host
}

enum class PairResult { PAIRED, UNREACHABLE, REFUSED, NO_BATTERY, NOT_STORED }

class RemoteDevices(private val context: Context, private val io: Executor) {
    private class Refused : IOException("The other side didn't accept the code")

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("devices", Context.MODE_PRIVATE) }
    private val network by lazy { Executors.newSingleThreadExecutor { Thread(it, "glance-lan") } }
    private val nsd by lazy { context.getSystemService(NsdManager::class.java) }
    private var loaded = false
    private var pending = 0
    private var lastAttempt = -RETRY_MS
    private var wantsRefresh = false
    var devices: List<RemoteDevice> = emptyList()
        private set
    var onChange: () -> Unit = {}

    init {
        io.execute {
            val stored = decode(prefs.getString(KEY, null))
            main.post {
                devices = stored
                loaded = true
                if (wantsRefresh) refresh()
                onChange()
            }
        }
    }

    val isPermitted: Boolean
        get() = Build.VERSION.SDK_INT < 37 ||
            context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    fun refresh() {
        if (!loaded) {
            wantsRefresh = true
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (devices.isEmpty() || pending > 0 || now - lastAttempt < RETRY_MS || !isPermitted) return
        lastAttempt = now
        for (device in devices) {
            pending++
            network.execute {
                val next = read(device)
                main.post {
                    pending--
                    if (next != null && devices.any { it.id == device.id }) {
                        store(devices.map { if (it.id == device.id) next else it })
                    }
                }
            }
        }
    }

    fun search(deliver: (List<String>) -> Unit) {
        val names = LinkedHashSet<String>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                main.post { names += service.serviceName }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                main.post { names -= service.serviceName }
            }
        }
        val started = try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            true
        } catch (e: SecurityException) {
            Diagnostics.problem("device.search", e)
            false
        }
        main.postDelayed({
            if (started) try {
                nsd.stopServiceDiscovery(listener)
            } catch (_: IllegalArgumentException) {
            }
            deliver(names.toList())
        }, if (started) SEARCH_MS else 0)
    }

    fun pair(service: String?, typed: RemoteAddress?, code: String, deliver: (PairResult) -> Unit) = network.execute {
        var result = PairResult.UNREACHABLE
        var address = typed
        var batteries = emptyList<RemoteBattery>()
        try {
            address = typed ?: service?.let(::resolve)
            if (address != null) {
                batteries = fetch(address, code)
                result = if (batteries.isEmpty()) PairResult.NO_BATTERY else PairResult.PAIRED
            }
        } catch (_: Refused) {
            result = PairResult.REFUSED
        } catch (_: IOException) {
            result = PairResult.UNREACHABLE
        } catch (_: JSONException) {
            result = PairResult.REFUSED
        }
        main.post { finishPairing(service, address, code, batteries, result, deliver) }
    }

    private fun finishPairing(
        service: String?, address: RemoteAddress?, code: String, batteries: List<RemoteBattery>, result: PairResult,
        deliver: (PairResult) -> Unit,
    ) {
        if (result != PairResult.PAIRED || address == null) return deliver(result)
        val known = devices
        network.execute {
            val same = known.firstOrNull { if (service != null) it.service == service else it.address == address }
                ?: known.firstOrNull { codes(it.id).load() == code }
            val id = same?.id ?: ((known.maxOfOrNull { it.id } ?: 0) + 1)
            val saved = try {
                codes(id).save(code)
                true
            } catch (e: GeneralSecurityException) {
                Diagnostics.problem("device.code", e)
                false
            }
            main.post {
                if (saved) store(devices.filter { it.id != id } + RemoteDevice(id, service ?: same?.service, address, batteries, System.currentTimeMillis()))
                deliver(if (saved) PairResult.PAIRED else PairResult.NOT_STORED)
            }
        }
    }

    fun remove(id: Int) {
        store(devices.filter { it.id != id })
        network.execute { codes(id).save(null) }
    }

    private fun codes(id: Int) = TokenStore(context, "device.$id")

    private fun store(next: List<RemoteDevice>) {
        devices = next
        io.execute { prefs.edit().putString(KEY, encode(next)).apply() }
        onChange()
    }

    private fun read(device: RemoteDevice): RemoteDevice? {
        val code = codes(device.id).load() ?: return null
        return try {
            readFrom(device, device.address, code)
        } catch (_: IOException) {
            val moved = device.service?.let(::resolve)?.takeIf { it != device.address } ?: return null
            try {
                readFrom(device, moved, code)
            } catch (_: IOException) {
                null
            }
        }
    }

    private fun readFrom(device: RemoteDevice, address: RemoteAddress, code: String): RemoteDevice {
        val batteries = try {
            fetch(address, code)
        } catch (e: JSONException) {
            Diagnostics.problem("device.parse")
            throw IOException(e)
        }
        return device.copy(address = address, batteries = batteries.ifEmpty { device.batteries }, readAt = System.currentTimeMillis())
    }

    private fun fetch(address: RemoteAddress, code: String): List<RemoteBattery> {
        val nonce = BatteryLink.hex(ByteArray(16).also(SecureRandom()::nextBytes))
        TrafficStats.setThreadStatsTag(TRAFFIC_TAG)
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address.host, address.port), TIMEOUT_MS)
                socket.soTimeout = TIMEOUT_MS
                socket.getOutputStream().write(BatteryLink.request(code, nonce).toByteArray())
                val input = BufferedInputStream(socket.getInputStream())
                val json = readLine(input)
                if (!BatteryLink.isGenuine(code, nonce, json, readLine(input))) throw Refused()
                return BatteryLink.parse(json)
            }
        } finally {
            TrafficStats.clearThreadStatsTag()
        }
    }

    private fun readLine(input: InputStream): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val next = input.read()
            if (next == '\n'.code) return out.toString("UTF-8")
            if (next < 0 || out.size() >= MAX_LINE) throw Refused()
            out.write(next)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolve(service: String): RemoteAddress? {
        val done = CountDownLatch(1)
        var found: RemoteAddress? = null
        val wanted = NsdServiceInfo().apply {
            serviceName = service
            serviceType = SERVICE_TYPE
        }
        try {
            nsd.resolveService(wanted, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done.countDown()
                override fun onServiceResolved(info: NsdServiceInfo) {
                    info.host?.hostAddress?.let { found = RemoteAddress(it, info.port) }
                    done.countDown()
                }
            })
        } catch (e: SecurityException) {
            Diagnostics.problem("device.resolve", e)
            return null
        }
        return if (done.await(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)) found else null
    }

    private fun encode(list: List<RemoteDevice>) = JSONArray(list.map {
        JSONObject().put("id", it.id).put("service", it.service).put("host", it.address.host).put("port", it.address.port)
            .put("batteries", BatteryLink.encode(it.batteries)).put("readAt", it.readAt)
    }).toString()

    private fun decode(text: String?): List<RemoteDevice> = try {
        val array = JSONArray(text ?: "[]")
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            RemoteDevice(
                item.getInt("id"), item.optString("service").ifEmpty { null }, RemoteAddress(item.getString("host"), item.getInt("port")),
                BatteryLink.decode(item.getJSONArray("batteries")), item.getLong("readAt"),
            )
        }
    } catch (_: JSONException) {
        Diagnostics.problem("device.load")
        emptyList()
    }

    private companion object {
        const val KEY = "list"
        const val SERVICE_TYPE = "_glance-battery._tcp"
        const val TIMEOUT_MS = 3_000
        const val SEARCH_MS = 4_000L
        const val RETRY_MS = 50_000L
        const val MAX_LINE = 8_192
        const val TRAFFIC_TAG = 0x48
    }
}
