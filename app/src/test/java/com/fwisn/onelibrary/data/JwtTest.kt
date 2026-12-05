package com.fwisn.onelibrary.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class JwtTest {

    private fun jwt(payload: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return "eyJhbGciOiJFUzI1NiJ9." + enc.encodeToString(payload.toByteArray()) + ".sig"
    }

    @Test
    fun expiresThirtySecondsEarly() {
        val info = Jwt.decode(jwt("""{"exp":1000}"""))!!
        assertFalse(info.isExpired(nowEpochSeconds = 969))
        assertTrue(info.isExpired(nowEpochSeconds = 970))
        assertTrue(info.isExpired(nowEpochSeconds = 2000))
    }

    @Test
    fun tokenWithoutExpiryNeverExpires() {
        val info = Jwt.decode(jwt("""{"userName":"x"}"""))!!
        assertNull(info.expiresAt)
        assertFalse(info.isExpired(nowEpochSeconds = Long.MAX_VALUE - 60))
    }

    @Test
    fun readsAlternativeClaimShapes() {
        val info = Jwt.decode(jwt("""{"user":"12345","signedIn":"true","displayName":""}"""))!!
        assertEquals("12345", info.userName)
        assertTrue(info.signedIn)
        // Blank strings count as missing.
        assertNull(info.displayName)
    }

    @Test
    fun nonGuestGroupIsPatronEvenWhenNotSignedIn() {
        assertTrue(Jwt.decode(jwt("""{"userGroup":"01","signedIn":false}"""))!!.isPatron)
        assertFalse(Jwt.decode(jwt("""{"signedIn":false}"""))!!.isPatron)
    }

    @Test
    fun garbageDecodesToNull() {
        assertNull(Jwt.decode("not a token"))
        assertNull(Jwt.decode("eyJ.%%%.sig"))
        assertNull(Jwt.decode("eyJhbGciOiJFUzI1NiJ9." + Base64.getUrlEncoder().encodeToString("[1,2]".toByteArray()) + ".sig"))
    }

    @Test
    fun recognisesJwtShape() {
        assertTrue(Jwt.looksLikeJwt(jwt("{}")))
        assertTrue(Jwt.looksLikeJwt("  " + jwt("{}") + "\n"))
        assertFalse(Jwt.looksLikeJwt("abc.def.ghi"))
        assertFalse(Jwt.looksLikeJwt("eyJabc.def"))
    }
}
