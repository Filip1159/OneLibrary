package com.fwisn.onelibrary.data

import org.json.JSONObject

/**
 * Cover images for catalogue records that come without one (the Wrocław catalogue sends only ISBNs).
 *
 * Two free sources, looked up by ISBN: Google Books (the source the Wrocław catalogue itself links,
 * queried for a whole page of results at once) and Open Library. Neither covers every Polish
 * edition, so a record may end up without a cover.
 */
object Covers {
    /** How many of a record's ISBNs to try; later ones are usually other editions. */
    const val MAX_ISBNS = 2

    private const val GOOGLE_LOOKUP = "https://books.google.com/books?jscmd=viewapi&callback=c&bibkeys="

    /** "978-83-271-6008-9" becomes "9788327160089"; null unless it is a 10- or 13-character ISBN. */
    fun normalizeIsbn(raw: String): String? {
        val isbn = raw.substringBefore('(').uppercase().filter { it.isDigit() || it == 'X' }
        val valid = when (isbn.length) {
            13 -> isbn.all(Char::isDigit)
            10 -> isbn.dropLast(1).all(Char::isDigit)
            else -> false
        }
        return isbn.takeIf { valid }
    }

    /** Open Library answers 404 (not a placeholder) when it has no cover, thanks to default=false. */
    fun openLibrary(isbn: String): String = "https://covers.openlibrary.org/b/isbn/$isbn-M.jpg?default=false"

    fun googleLookupUrl(isbns: Collection<String>): String =
        GOOGLE_LOOKUP + isbns.joinToString(",") { "ISBN:$it" }

    /**
     * Parses the JSONP reply of [googleLookupUrl] into ISBN to thumbnail URL, for the ISBNs that
     * have a cover. Asks for a larger image than the default thumbnail.
     */
    fun parseGoogle(body: String): Map<String, String> {
        val json = body.substringAfter('(', "").substringBeforeLast(')', "")
        if (json.isBlank()) return emptyMap()
        val root = JSONObject(json)
        return root.keys().asSequence().mapNotNull { key ->
            val url = root.optJSONObject(key)?.optStringOrNull("thumbnail_url") ?: return@mapNotNull null
            val https = url.replaceFirst(Regex("^http://"), "https://").replace(Regex("([?&]zoom=)\\d+")) { it.groupValues[1] + "1" }
            key.removePrefix("ISBN:") to https
        }.toMap()
    }

    /** Puts each result's Google cover, when there is one, ahead of its other candidates. */
    fun withGoogleCovers(results: List<SearchResult>, google: Map<String, String>): List<SearchResult> =
        results.map { r ->
            val thumb = r.isbns.firstNotNullOfOrNull { google[it] } ?: return@map r
            r.copy(coverUrls = listOf(thumb) + r.coverUrls)
        }
}
