package com.manjul.glance.integration.launcher

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.LocaleList
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import com.manjul.glance.core.storage.ConfigStore
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.feature.drawer.AppEntry
import com.manjul.glance.feature.drawer.AppIndex
import com.manjul.glance.feature.sets.AppSet
import java.util.concurrent.Executor

class AppShortcut(val packageName: String, val id: String, val user: UserHandle, val label: String)

/** Installed launchable applications across profiles, kept current through LauncherApps callbacks. */
class AppRepository(private val context: Context, private val config: ConfigStore, private val io: Executor) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val users = context.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val cache by lazy { context.getSharedPreferences("cache", Context.MODE_PRIVATE) }
    private val listeners = ArrayList<() -> Unit>()
    val icons = AppIcons(context, io)
    private var labels: Map<AppKey, String> = emptyMap()
    private var aliases: Map<AppKey, String> = emptyMap()
    private var sets: List<AppSet> = emptyList()
    private var generation = 0
    private val changed = LinkedHashSet<Pair<String, UserHandle>>()
    private val readChanged = Runnable(::loadChanged)
    private var locales = context.resources.configuration.locales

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
        loadAll("start")
        config.addListener(::onConfig)
        launcherApps.registerCallback(Changes(), main)
        context.registerReceiver(ProfileChanges(), IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
        })
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** App names follow the language. Other changes to the configuration, such as rotation, leave them alone. */
    fun onLocales(next: LocaleList) {
        if (next == locales) return
        locales = next
        loadAll("language")
    }

    /** Several changes often come at once, so they are read together. */
    private fun reload(packageName: String, user: UserHandle) {
        icons.forget(packageName)
        changed += packageName to user
        main.removeCallbacks(readChanged)
        main.postDelayed(readChanged, RELOAD_DELAY_MS)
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
        loadAll("developer")
    }

    /** Developer tool: pads the list in memory to test long lists. The next change to an app or a new start removes it. */
    fun padForTesting(count: Int) {
        val padded = LinkedHashMap(labels)
        for (i in 0 until count) {
            val letter = 'A' + i % 26
            padded[AppKey("test.padding$i", "Main", 0)] = "$letter test app $i"
        }
        publish(padded)
    }

    /** Reads every app. Only needed at the start and when all names or profiles may have changed. */
    private fun loadAll(reason: String) = io.execute {
        val found = LinkedHashMap<AppKey, String>()
        Diagnostics.time("apps.load.$reason") {
            // A locked or removed profile must not empty the rest of the list.
            for (user in launcherApps.profiles) read(null, user)?.let(found::putAll)
        }
        if (found.isNotEmpty()) main.post { publishAndStore(found) }
    }

    /** One app was installed, updated or changed; reading all the others again would tell nothing new. */
    private fun loadChanged() {
        val batch = changed.toList()
        changed.clear()
        io.execute {
            val found = Diagnostics.time("apps.load.changed") { batch.map { (name, user) -> read(name, user) } }
            main.post {
                if (labels.isEmpty()) return@post loadAll("start")
                val next = LinkedHashMap(labels)
                for ((i, change) in batch.withIndex()) {
                    val now = found[i] ?: continue
                    val serial = users.getSerialNumberForUser(change.second)
                    next.keys.removeAll { it.packageName == change.first && it.userSerial == serial }
                    next.putAll(now)
                }
                publishAndStore(next)
            }
        }
    }

    /** The launchable activities of one package, or of all. Null if the profile cannot be read now. */
    private fun read(packageName: String?, user: UserHandle): Map<AppKey, String>? {
        val serial = users.getSerialNumberForUser(user)
        val activities = try {
            launcherApps.getActivityList(packageName, user)
        } catch (e: RuntimeException) {
            Log.w("Glance", "Could not list apps for profile $serial", e)
            Diagnostics.problem("apps.load", e)
            return null
        }
        val found = LinkedHashMap<AppKey, String>()
        for (activity in activities) {
            val component = activity.componentName
            if (component.packageName == context.packageName) continue
            found[AppKey(component.packageName, component.className, serial)] =
                activity.label?.toString()?.replace('\n', ' ')?.trim().orEmpty().ifEmpty { component.packageName }
        }
        return found
    }

    private fun publishAndStore(next: Map<AppKey, String>) {
        if (next != labels) io.execute {
            cache.edit().putString(KEY_LABELS, next.entries.joinToString("\n") { "${it.key.encode()}\t${it.value}" }).apply()
        }
        publish(next)
    }

    private fun onConfig(value: GlanceConfig) {
        if (value.aliases == aliases && value.sets == sets) return
        aliases = value.aliases
        sets = value.sets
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
        val sets = sets
        io.execute {
            val built = Diagnostics.time("apps.index") { 
                val extras = sets.map { AppEntry(it.key, it.label, null) } + AppEntry(SETTINGS, "Glance settings", null)
                AppIndex(labels.map { (key, label) -> AppEntry(key, label, aliases[key]) }, extras)
            }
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
                old.copy(
                    favourites = old.favourites.filterNot(gone),
                    aliases = old.aliases.filterKeys { !gone(it) },
                    sets = old.sets.map { it.copy(apps = it.apps.filterNot(gone)) },
                )
            }
            reload(packageName, user)
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) = reload(packageName, user)
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload(packageName, user)
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = names.forEach { reload(it, user) }
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) = names.forEach { reload(it, user) }
    }

    private inner class ProfileChanges : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = loadAll("profile")
    }

    companion object {
        /** Stands for Glance's own settings in search. Real package names contain a dot. */
        val SETTINGS = AppKey("glance", "settings", 0)
        private const val KEY_LABELS = "labels"
        private const val KEY_RECENT = "recent"
        private const val RELOAD_DELAY_MS = 150L
        private const val MAX_SHORTCUTS = 4
    }
}
