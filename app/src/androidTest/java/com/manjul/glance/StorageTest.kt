package com.manjul.glance

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.manjul.glance.core.storage.ConfigStore
import com.manjul.glance.feature.notes.NotesStore
import com.manjul.glance.feature.pocket.DraftStore
import com.manjul.glance.integration.github.TokenStore
import com.manjul.glance.integration.launcher.AppKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Real preferences and a real keystore, kept in separate files so nobody's settings are touched. */
@RunWith(AndroidJUnit4::class)
class StorageTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences("test_$name", mode)

        override fun getApplicationContext(): Context = this
    }

    @After fun cleanUp() {
        for (name in listOf("config", "notes", "pocket", "secrets")) instrumentation.targetContext.deleteSharedPreferences("test_$name")
    }

    /** Creates a store as a new process would, runs [use] on the main thread, and waits for its writes. */
    private fun <S, T> session(create: (java.util.concurrent.Executor) -> S, use: (S) -> T): T {
        val io = Executors.newSingleThreadExecutor()
        var store: S? = null
        instrumentation.runOnMainSync { store = create(io) }
        io.submit {}.get()
        instrumentation.waitForIdleSync()
        var result: T? = null
        instrumentation.runOnMainSync { result = use(store!!) }
        io.shutdown()
        io.awaitTermination(5, TimeUnit.SECONDS)
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    @Test fun settingsSurviveANewProcess() {
        session({ ConfigStore(context, it) }) { store -> store.update { it.copy(homeTextSp = 38) } }
        assertEquals(38, session({ ConfigStore(context, it) }) { it.current.homeTextSp })
    }

    @Test fun notesSurviveANewProcess() {
        session({ NotesStore(context, it) }) { it.add("चिया\nand milk") }
        assertEquals(listOf("चिया\nand milk"), session({ NotesStore(context, it) }) { store -> store.notes.map { it.text } })
    }

    @Test fun expenseOfferSurvivesANewProcessThenExpires() {
        val hour = 60 * 60 * 1000L
        val wallet = AppKey("com.wallet", "Main", 0)
        session({ DraftStore(context, it) }) { it.offer(5 * hour, wallet) }
        session({ DraftStore(context, it) }) { store ->
            assertTrue(store.hasOffer(6 * hour))
            assertEquals(wallet, store.offeredApp)
            assertFalse(store.hasOffer(6 * hour + 1))
            store.dropOffer()
        }
        assertFalse(session({ DraftStore(context, it) }) { it.hasOffer(5 * hour) })
    }

    @Test fun tokenIsEncryptedAndCanBeRemoved() {
        val tokens = TokenStore(context)
        tokens.save("secret-value")
        assertEquals("secret-value", tokens.load())
        assertFalse(context.getSharedPreferences("secrets", 0).all.values.any { "secret" in it.toString() })
        tokens.save(null)
        assertNull(tokens.load())
    }
}
