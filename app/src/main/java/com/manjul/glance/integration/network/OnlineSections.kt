package com.manjul.glance.integration.network

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import com.manjul.glance.integration.github.GitHub
import com.manjul.glance.integration.github.TokenStore
import com.manjul.glance.integration.weather.City
import com.manjul.glance.integration.weather.Weather
import org.json.JSONException
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.concurrent.Executors

/** Everything in Glance that can use the Internet. Created only once Weather or GitHub has been set up. */
class OnlineSections(context: Context) {
    private val network = Executors.newSingleThreadExecutor { Thread(it, "glance-net") }
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { context.getSharedPreferences("online", Context.MODE_PRIVATE) }
    private val tokens by lazy { TokenStore(context) }

    val weather = CachedSource("weather", { prefs }, network, 30 * 60_000L, Weather::fetch, Weather::parse)
    val github = CachedSource("github", { prefs }, network, 60 * 60_000L, { GitHub.fetch(it, tokens.load()) }, GitHub::parse)

    /** Delivers null if the search failed, as opposed to finding nothing. */
    fun searchCities(name: String, deliver: (List<City>?) -> Unit) = network.execute {
        val found = try {
            Weather.search(name)
        } catch (e: IOException) {
            Log.w("Glance", "City search failed: ${e.javaClass.simpleName}")
            Diagnostics.problem("city.search")
            null
        } catch (_: JSONException) {
            null
        }
        main.post { deliver(found) }
    }

    fun saveToken(token: String?, deliver: (Boolean) -> Unit) = network.execute {
        val saved = try {
            tokens.save(token)
            true
        } catch (e: GeneralSecurityException) {
            Log.w("Glance", "The Android Keystore refused the token", e)
            Diagnostics.problem("token.save", e)
            false
        }
        main.post { deliver(saved) }
    }
}
