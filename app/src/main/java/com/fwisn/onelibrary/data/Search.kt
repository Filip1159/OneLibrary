package com.fwisn.onelibrary.data

enum class Availability { AVAILABLE, UNAVAILABLE, UNKNOWN }

/** One branch/library holding copies of a title. */
data class Holding(
    val location: String,
    val available: Boolean?,
    /** Extra info such as "1 z 2" or a call number. */
    val detail: String?,
    /** Google Maps link to the location. */
    val mapUrl: String? = null,
)

data class SearchResult(
    /** Stable id within its library, used to drop duplicates. */
    val id: String,
    val title: String,
    val author: String?,
    val year: String?,
    val type: String?,
    val availability: Availability,
    /** Short human-readable availability, e.g. "Available at 2 of 3 branches". */
    val availabilityText: String?,
    val holdings: List<Holding>,
    /** The record in the library's own catalogue. */
    val url: String,
    /** ISBNs of the edition, normalised (digits and X only). */
    val isbns: List<String> = emptyList(),
    /** Cover image candidates, best first; the app shows the first one that loads. */
    val coverUrls: List<String> = emptyList(),
)

data class SearchPage(
    val results: List<SearchResult>,
    val total: Int?,
    /** False when [total] is only a lower bound (several merged sub-searches). */
    val totalIsExact: Boolean,
    val hasMore: Boolean,
)

internal fun availabilityOf(holdings: List<Holding>): Availability = when {
    holdings.any { it.available == true } -> Availability.AVAILABLE
    holdings.isNotEmpty() && holdings.all { it.available == false } -> Availability.UNAVAILABLE
    else -> Availability.UNKNOWN
}

/** Contributor roles catalogues append to names ("Prus, Bolesław Autor"). */
internal val ROLE_WORDS = listOf(
    "Autor", "Tłumaczenie", "Tłumacz", "Przekład", "Ilustracje", "Ilustrator", "Redakcja",
    "Opracowanie", "Wstęp", "Posłowie", "Lektor", "Komentarz", "Wybór", "Fotografie",
)

/**
 * Strips life dates, Primo's "$$Q" suffix and a trailing role:
 * "Prus, Bolesław (1847-1912) Autor$$QPrus" becomes "Prus, Bolesław".
 */
internal fun cleanPersonName(raw: String): String {
    var name = raw.substringBefore("$$").replace(Regex("\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ")
        .trim().trim('.', ',', ' ')
    ROLE_WORDS.firstOrNull { name.endsWith(" $it", ignoreCase = true) }?.let {
        name = name.dropLast(it.length).trim().trim('.', ',', ' ')
    }
    return name
}
