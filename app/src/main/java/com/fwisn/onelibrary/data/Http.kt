package com.fwisn.onelibrary.data

import java.io.IOException
import java.net.HttpCookie
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpResult(val code: Int, val body: String) {
    val isRedirect: Boolean get() = code in 300..399
}

/** Minimal blocking HTTP helper. Redirects are never followed: both sites signal "not logged in" with one. */
object Http {
    private const val TIMEOUT_MS = 20_000

    fun encodeForm(form: Map<String, String>): String = encodePairs(form.toList())

    /** Like [encodeForm] but allows repeated keys. */
    fun encodePairs(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /**
     * @param cookies if given, sent as the Cookie header and updated from Set-Cookie replies.
     */
    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
        cookies: MutableMap<String, String>? = null,
        jsonBody: String? = null,
    ): HttpResult {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.requestMethod = method
            headers.forEach(conn::setRequestProperty)
            if (!cookies.isNullOrEmpty()) {
                conn.setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
            }
            if (form != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                conn.outputStream.use { it.write(encodeForm(form).toByteArray(Charsets.UTF_8)) }
            } else if (jsonBody != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json;charset=utf-8")
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (cookies != null) storeCookies(conn, cookies)
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpResult(code, body)
        } catch (e: IOException) {
            throw NetworkException("Network error: ${e.message}")
        } finally {
            conn.disconnect()
        }
    }

    private fun storeCookies(conn: HttpURLConnection, jar: MutableMap<String, String>) {
        conn.headerFields
            .filterKeys { it != null && it.equals("Set-Cookie", ignoreCase = true) }
            .values.flatten()
            .forEach { header ->
                val parsed = try {
                    HttpCookie.parse(header)
                } catch (e: IllegalArgumentException) {
                    emptyList()
                }
                parsed.forEach { c -> if (c.hasExpired() || c.value.isEmpty()) jar.remove(c.name) else jar[c.name] = c.value }
            }
    }
}
