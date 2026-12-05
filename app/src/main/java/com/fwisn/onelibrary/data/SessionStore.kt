package com.fwisn.onelibrary.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Per-library session token, login name and (only if the user opts in) password, in app-private storage.
 * The password is encrypted with a key that never leaves the Android Keystore.
 */
class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    init {
        // Version 1 of the app only knew the Wrocław library and stored "jwt" and "username".
        if (prefs.contains("jwt") || prefs.contains("username")) {
            prefs.edit {
                prefs.getString("jwt", null)?.let { putString(key("token", Library.WROCLAW), it) }
                prefs.getString("username", null)?.let { putString(key("username", Library.WROCLAW), it) }
                remove("jwt")
                remove("username")
            }
        }
    }

    fun token(lib: Library): String? = prefs.getString(key("token", lib), null)

    fun setToken(lib: Library, token: String?) = prefs.edit {
        if (token == null) remove(key("token", lib)) else putString(key("token", lib), token)
    }

    fun username(lib: Library): String = prefs.getString(key("username", lib), "") ?: ""

    fun setUsername(lib: Library, username: String) = prefs.edit { putString(key("username", lib), username) }

    /** Whether a password is saved, without decrypting it. */
    fun hasPassword(lib: Library): Boolean = prefs.contains(key("password", lib))

    fun password(lib: Library): String? = prefs.getString(key("password", lib), null)?.let(PasswordCipher::decrypt)

    fun setPassword(lib: Library, password: String?) = prefs.edit {
        val encrypted = password?.let(PasswordCipher::encrypt)
        if (encrypted == null) remove(key("password", lib)) else putString(key("password", lib), encrypted)
    }

    var lastLibrary: Library
        get() = prefs.getString("lastLibrary", null)?.let { name -> Library.entries.find { it.name == name } }
            ?: Library.WROCLAW
        set(value) = prefs.edit { putString("lastLibrary", value.name) }

    /** Forgets the session and the saved password; keeps the login name for convenience. */
    fun clearSession(lib: Library) = prefs.edit {
        remove(key("token", lib))
        remove(key("password", lib))
    }

    private fun key(what: String, lib: Library) = "${what}_${lib.name}"
}

private object PasswordCipher {
    private const val ALIAS = "library_password_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    } catch (e: Exception) {
        null
    }

    fun decrypt(stored: String): String? = try {
        val bytes = Base64.getDecoder().decode(stored)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        }
        String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}
