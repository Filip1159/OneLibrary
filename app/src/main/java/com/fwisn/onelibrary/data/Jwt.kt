package com.fwisn.onelibrary.data

import org.json.JSONObject
import java.util.Base64

/** The claims of a Primo JWT that the app cares about. */
data class JwtInfo(
    val userName: String?,
    val displayName: String?,
    val userGroup: String?,
    val signedIn: Boolean,
    /** Expiry in epoch seconds. */
    val expiresAt: Long?,
) {
    /** Same rule the Primo web client uses: signed in, or a user group other than GUEST. */
    val isPatron: Boolean get() = signedIn || (userGroup != null && userGroup != "GUEST")

    fun isExpired(nowEpochSeconds: Long = System.currentTimeMillis() / 1000): Boolean =
        expiresAt != null && expiresAt <= nowEpochSeconds + 30
}

object Jwt {
    /** Decodes the payload of a JWT without verifying it (the server verifies it). */
    fun decode(token: String): JwtInfo? = try {
        val payload = token.trim().split('.').getOrNull(1) ?: return null
        val json = JSONObject(String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8))
        JwtInfo(
            userName = json.optStringOrNull("userName") ?: json.optStringOrNull("user"),
            displayName = json.optStringOrNull("displayName"),
            userGroup = json.optStringOrNull("userGroup"),
            signedIn = json.opt("signedIn").let { it == true || it == "true" },
            expiresAt = if (json.has("exp")) json.optLong("exp") else null,
        )
    } catch (e: Exception) {
        null
    }

    fun looksLikeJwt(s: String): Boolean = s.trim().split('.').size == 3 && s.trim().startsWith("eyJ")
}

internal fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
