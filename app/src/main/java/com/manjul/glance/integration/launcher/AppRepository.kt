package com.manjul.glance.integration.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import com.manjul.glance.core.storage.ConfigStore
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.feature.drawer.AppEntry
import com.manjul.glance.feature.drawer.AppIndex
import java.util.concurrent.Executor

class AppShortcut(val packageName: String, val id: String, val user: UserHandle, val label: String)

/** Installed launchable applications across profiles, kept current through LauncherApps callbacks. */
class AppRepository(private val context: Context, private val config: ConfigStore, private val io: Executor) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val cache by lazy { context.getSharedPreferences("cache", Context.MODE_PRIVATE) }
    private val listeners = ArrayList<() -> Unit>()
    private var labels: Map<AppKey, String> = emptyMap()
    private var aliases: Map<AppKey, String> = emptyMap()
    private var generation = 0
    private val reload = Runnable { io.execute(::timedLoad) }

    /** Null until the first list, cached or fresh, is ready. */
    var index: AppIndex? = null
        private set

    /** Recently launched, newest first. */
    var recent: List<AppKey> = emptyList()
        private set

    init {
        io.execute {
            val storedLabels = cache.getString(KEY_LABELS, null)?.let(::decodeLabels).orEmpty()
            val storedRecent = cache.getString(KEY_RECENT, null)?.lines()?.mapNotNull(AppKey::parse).orEmpty()
            main.post {
                recent = (recent + storedRecent).distinct().take(AppIndex.RECENT_LIMIT)
                if (labels.isEmpty() && storedLabels.isNotEmpty()) publish(storedLabels)
            }
        }
        io.execute(::timedLoad)
        config.addListener(::onConfig)
        launcherApps.registerCallback(Changes(), main)
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Catches changes that have no callback, such as a new system language or a new profile. */
    fun refresh() {
        main.removeCallbacks(reload)
        main.postDelayed(reload, RELOAD_DELAY_MS)
    }

    fun launch(key: AppKey, source: Rect?): Boolean = withUser(key) { user ->
        launcherApps.startMainActivity(ComponentName(key.packageName, key.className), user, source, null)
        recent = (listOf(key) + recent).distinct().take(AppIndex.RECENT_LIMIT)
        val snapshot = recent.joinToString("\n") { it.encode() }
        io.execute { cache.edit().putString(KEY_RECENT, snapshot).apply() }
    }

    fun showInfo(key: AppKey, source: Rect?): Boolean = withUser(key) { user ->
        launcherApps.startAppDetailsActivity(ComponentName(key.packageName, key.className), user, source, null)
    }

    fun requestUninstall(key: AppKey): Boolean = withUser(key) { user ->
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", key.packageName, null))
                .putExtra(Intent.EXTRA_USER, user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** False for apps that ship with the system, which Android can only disable. */
    fun canUninstall(key: AppKey): Boolean {
        val user = users.getUserForSerialNumber(key.userSerial) ?: return false
        return try {
            launcherApps.getApplicationInfo(key.packageName, 0, user).flags and ApplicationInfo.FLAG_SYSTEM == 0
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Shortcuts an app publishes. Android only shares these with the default launcher. */
    fun shortcuts(key: AppKey): List<AppShortcut> {
        val user = users.getUserForSerialNumber(key.userSerial) ?: return emptyList()
        return try {
            if (!launcherApps.hasShortcutHostPermission()) return emptyList()
            val query = LauncherApps.ShortcutQuery()
                .setPackage(key.packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST,
                )
            launcherApps.getShortcuts(query, user).orEmpty()
                .filter { it.isEnabled && (it.activity == null || it.activity?.className == key.className) }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                .take(MAX_SHORTCUTS)
                .mapNotNull { info ->
                    val label = info.shortLabel?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    AppShortcut(info.`package`, info.id, user, label)
                }
        } catch (e: IllegalStateException) {
            Log.w("Glance", "Shortcuts are locked for this profile", e)
            Diagnostics.problem("shortcuts.locked", e)
            emptyList()
        } catch (e: SecurityException) {
            Log.w("Glance", "Shortcuts are not available", e)
            Diagnostics.problem("shortcuts.unavailable", e)
            emptyList()
        }
    }

    fun launchShortcut(shortcut: AppShortcut): Boolean = try {
        launcherApps.startShortcut(shortcut.packageName, shortcut.id, null, null, shortcut.user)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Glance", "Shortcut is gone", e)
        Diagnostics.problem("shortcut.launch", e)
        false
    } catch (e: IllegalStateException) {
        Log.w("Glance", "Shortcut is locked", e)
        Diagnostics.problem("shortcut.launch", e)
        false
    } catch (e: SecurityException) {
        Log.w("Glance", "Shortcut is not permitted", e)
        Diagnostics.problem("shortcut.launch", e)
        false
    }

    fun launchShortcut(key: AppKey, id: String): Boolean {
        val user = users.getUserForSerialNumber(key.userSerial) ?: return false
        return launchShortcut(AppShortcut(key.packageName, id, user, ""))
    }

    private inline fun withUser(key: AppKey, action: (UserHandle) -> Unit): Boolean {
        val user = users.getUserForSerialNumber(key.userSerial) ?: return false
        return try {
            action(user)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w("Glance", "Not launchable: ${key.encode()}", e)
            Diagnostics.problem("app.launch", e)
            false
        } catch (e: SecurityException) {
            Log.w("Glance", "Not permitted: ${key.encode()}", e)
            Diagnostics.problem("app.launch", e)
            false
        }
    }

    /** Developer tool: forgets stored labels and recents, then reads everything again. */
    fun clearCache() {
        recent = emptyList()
        labels = emptyMap()
        io.execute { cache.edit().clear().apply() }
        refresh()
    }

    /** Developer tool: pads the list in memory to test long lists. The next refresh removes it. */
    fun padForTesting(count: Int) {
        val padded = LinkedHashMap(labels)
        for (i in 0 until count) {
            val letter = 'A' + i % 26
            padded[AppKey("test.padding$i", "Main", 0)] = "$letter test app $i"
        }
        publish(padded)
    }

    private fun timedLoad() = Diagnostics.time("apps.load", ::load)

    private fun load() {
        val found = LinkedHashMap<AppKey, String>()
        for (user in launcherApps.profiles) {
            val serial = users.getSerialNumberForUser(user)
            // A locked or removed profile must not empty the rest of the list.
            val activities = try {
                launcherApps.getActivityList(null, user)
            } catch (e: RuntimeException) {
                Log.w("Glance", "Could not list apps for profile $serial", e)
                Diagnostics.problem("apps.load", e)
                continue
            }
            for (activity in activities) {
                val component = activity.componentName
                if (component.packageName == context.packageName) continue
                found[AppKey(component.packageName, component.className, serial)] =
                    activity.label?.toString()?.replace('\n', ' ')?.trim().orEmpty().ifEmpty { component.packageName }
            }
        }
        if (found.isEmpty()) return
        cache.edit().putString(KEY_LABELS, found.entries.joinToString("\n") { "${it.key.encode()}\t${it.value}" }).apply()
        main.post { publish(found) }
    }

    private fun onConfig(value: GlanceConfig) {
        if (value.aliases == aliases) return
        aliases = value.aliases
        if (labels.isNotEmpty()) rebuild()
    }

    private fun publish(next: Map<AppKey, String>) {
        if (next == labels && index != null) return
        labels = next
        rebuild()
    }

    /** Collation of a large list is slow enough to keep off the main thread; stale results are dropped. */
    private fun rebuild() {
        val request = ++generation
        val labels = labels
        val aliases = aliases
        io.execute {
            val built = Diagnostics.time("apps.index") { AppIndex(labels.map { (key, label) -> AppEntry(key, label, aliases[key]) }) }
            main.post {
                if (request == generation) {
                    index = built
                    for (listener in listeners.toList()) listener()
                }
            }
        }
    }

    private fun decodeLabels(text: String): Map<AppKey, String> = text.lineSequence().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab < 0) null else AppKey.parse(line.substring(0, tab))?.let { it to line.substring(tab + 1) }
    }.toMap()

    private inner class Changes : LauncherApps.Callback() {
        /** Sent for real removals only, never while an app is being updated. */
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            val serial = users.getSerialNumberForUser(user)
            config.update { old ->
                val gone = { key: AppKey -> key.packageName == packageName && key.userSerial == serial }
                old.copy(favourites = old.favourites.filterNot(gone), aliases = old.aliases.filterKeys { !gone(it) })
            }
            refresh()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    private companion object {
        const val KEY_LABELS = "labels"
        const val KEY_RECENT = "recent"
        const val RELOAD_DELAY_MS = 150L
        const val MAX_SHORTCUTS = 4
    }
}
