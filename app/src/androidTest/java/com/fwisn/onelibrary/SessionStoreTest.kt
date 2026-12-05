package com.fwisn.onelibrary

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fwisn.onelibrary.data.AppSettings
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.data.SessionStore
import com.fwisn.onelibrary.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Needs a device: the password key lives in the Android Keystore. */
@RunWith(AndroidJUnit4::class)
class SessionStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val sessionPrefs get() = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    @Before
    fun clearPrefs() {
        sessionPrefs.edit().clear().commit()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun passwordIsStoredEncrypted() {
        val store = SessionStore(context)
        assertFalse(store.hasPassword(Library.WROCLAW))

        store.setPassword(Library.WROCLAW, "zażółć-gęślą-jaźń")

        assertTrue(store.hasPassword(Library.WROCLAW))
        assertEquals("zażółć-gęślą-jaźń", store.password(Library.WROCLAW))
        // A new instance reads the same value back.
        assertEquals("zażółć-gęślą-jaźń", SessionStore(context).password(Library.WROCLAW))
        // What lands on disk is not the plain text.
        val onDisk = sessionPrefs.all.values.filterIsInstance<String>()
        assertFalse(onDisk.any { it.contains("zażółć") })
        assertNull(store.password(Library.TRZEBNICA))
    }

    @Test
    fun librariesAreKeptApart() {
        val store = SessionStore(context)
        store.setUsername(Library.WROCLAW, "card-1")
        store.setUsername(Library.TRZEBNICA, "login-2")
        store.setToken(Library.TRZEBNICA, "cookie=1")

        assertEquals("card-1", store.username(Library.WROCLAW))
        assertEquals("login-2", store.username(Library.TRZEBNICA))
        assertNull(store.token(Library.WROCLAW))
        assertEquals("cookie=1", store.token(Library.TRZEBNICA))

        store.setToken(Library.TRZEBNICA, null)
        assertNull(store.token(Library.TRZEBNICA))
    }

    @Test
    fun clearSessionKeepsTheLoginName() {
        val store = SessionStore(context)
        store.setUsername(Library.WROCLAW, "card-1")
        store.setToken(Library.WROCLAW, "jwt")
        store.setPassword(Library.WROCLAW, "secret")

        store.clearSession(Library.WROCLAW)

        assertNull(store.token(Library.WROCLAW))
        assertFalse(store.hasPassword(Library.WROCLAW))
        assertEquals("card-1", store.username(Library.WROCLAW))
    }

    @Test
    fun migratesVersionOneKeys() {
        sessionPrefs.edit().putString("jwt", "old-token").putString("username", "old-card").commit()

        val store = SessionStore(context)

        assertEquals("old-token", store.token(Library.WROCLAW))
        assertEquals("old-card", store.username(Library.WROCLAW))
        assertFalse(sessionPrefs.contains("jwt"))
        assertFalse(sessionPrefs.contains("username"))
    }

    @Test
    fun remembersLastLibrary() {
        assertEquals(Library.WROCLAW, SessionStore(context).lastLibrary)
        SessionStore(context).lastLibrary = Library.TRZEBNICA
        assertEquals(Library.TRZEBNICA, SessionStore(context).lastLibrary)

        sessionPrefs.edit().putString("lastLibrary", "REMOVED_LIBRARY").commit()
        assertEquals(Library.WROCLAW, SessionStore(context).lastLibrary)
    }

    @Test
    fun appSettingsDefaultsAndPersistence() {
        val settings = AppSettings(context)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertFalse(settings.wallpaperColors)

        settings.themeMode = ThemeMode.DARK
        settings.wallpaperColors = true

        val reread = AppSettings(context)
        assertEquals(ThemeMode.DARK, reread.themeMode)
        assertTrue(reread.wallpaperColors)
    }
}
