package com.fwisn.onelibrary.data

import java.net.URLEncoder

/** Google Maps links for library locations. */
object LibraryMaps {
    /**
     * The Wrocław library's own map pin for each branch, by branch number: the `stackMapUrl` its
     * catalogue sends with every holding. Collected from the catalogue on 2026-12-05; search results
     * carry the live link, this table covers loans, whose data has no link.
     */
    private val WROCLAW_BRANCHES = mapOf(
        "01" to "https://maps.app.goo.gl/2cLPPTm7KZFKfYD3A", // Sztabowa
        "02" to "https://maps.app.goo.gl/MR6PighbNR67A21C9", // Eluarda
        "03" to "https://maps.app.goo.gl/Djobzn5P5ar6fVaN9", // Morelowskiego
        "04" to "https://maps.app.goo.gl/HUnRQUhMBySWEcjp6", // Wieczysta
        "05" to "https://maps.app.goo.gl/pcsgYiTMmZm83Tm86", // Namysłowska
        "06" to "https://maps.app.goo.gl/BGp37M7y3HkZ76e5A", // Lwowska
        "07" to "https://maps.app.goo.gl/WVe8NjN6282Hh7TM8", // Suwalska
        "08" to "https://maps.app.goo.gl/hC3C6HTmEPorA4aZ6", // Głogowska
        "09" to "https://maps.app.goo.gl/okyYzJJLpnafnisN6", // Wielkopolska
        "10" to "https://maps.app.goo.gl/xx2kyjScsXKgdjRY7", // Jelenia
        "11" to "https://maps.app.goo.gl/xSfkyBNArxcf1Q3b6", // Krzywoustego
        "12" to "https://maps.app.goo.gl/ZWh9iB78xVLGzuFm7", // Piłsudskiego
        "14" to "https://maps.app.goo.gl/iP7xcfA2ZXQhpdqQ9", // Grapowa
        "15" to "https://maps.app.goo.gl/DwbwjPBcZkUM3WHE6", // Tymiankowa
        "16" to "https://maps.app.goo.gl/wPtx3SJjETtf6b496", // Kolista
        "17" to "https://maps.app.goo.gl/nY5BedTcwxm5rPF48", // Nenckiego
        "18" to "https://maps.app.goo.gl/aKyJeA5ZEc4SEqTo9", // Grabiszyńska
        "19" to "https://maps.app.goo.gl/JGVv76Knp3MyzN2L6", // Sołtysowicka
        "20" to "https://maps.app.goo.gl/arNCKmCWy5WdrtC7A", // Majakowskiego
        "22" to "https://maps.app.goo.gl/V8Q7hManmRcXgFpQA", // Chociebuska
        "23" to "https://maps.app.goo.gl/upNMAuPnpvNpeudH8", // Ikara
        "26" to "https://maps.app.goo.gl/4R2jL1LLniJJsGWGA", // Olszewskiego
        "27" to "https://maps.app.goo.gl/43cHoYTiKyFGDVm58", // Łokietka
        "29" to "https://maps.app.goo.gl/PoWmvt7Lw5SG4u4YA", // Reja
        "32" to "https://maps.app.goo.gl/YdXagm2h9hqm5fBn6", // 8 Maja
        "37" to "https://maps.app.goo.gl/cjpQoq8jr5xKJNuZ6", // Sempołowskiej
        "40" to "https://maps.app.goo.gl/BMDCPg2kzMWXm5ui7", // Przybyszewskiego
        "42" to "https://maps.app.goo.gl/eWwPcgqJnCGFuk88A", // Serbska
        "44" to "https://maps.app.goo.gl/yA5Zy5HXM26fDJsu7", // Powstańców Śl.
        "45" to "https://maps.app.goo.gl/XZZxBvPbbNpwuYTD8", // Traugutta
        "46" to "https://maps.app.goo.gl/v3ZHUTkEopMSrryaA", // Tarnogórska
        "47" to "https://maps.app.goo.gl/3iqMuAFcEBNn6uxs6", // Wietnamska
        "54" to "https://maps.app.goo.gl/LSnBEVxxj9aLf8ku7", // Jesienna
        "55" to "https://maps.app.goo.gl/HMGh54vsofBSUEEp7", // Zielińskiego
        "57" to "https://maps.app.goo.gl/wvsK2QE3jEDawGaY8", // Szewska
        "58" to "https://maps.app.goo.gl/TX5Qhhju8akrino2A", // Teatralny
        "63" to "https://maps.app.goo.gl/aNSyyTwafge6tD6t6", // Wyzwolenia
    )

    /** Branch names look like "26 - Olszewskiego". */
    private val BRANCH = Regex("""^\s*(\d{1,3})\s*-\s*(.+)$""")

    /** A Google Maps search, which opens the Maps app when installed. */
    fun search(query: String): String =
        "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(query, "UTF-8")

    /** Branch number of a Wrocław location name ("26 - Olszewskiego" gives "26", "1 - Sztabowa" gives "01"). */
    fun wroclawBranchCode(name: String?): String? =
        name?.let { BRANCH.find(it) }?.groupValues?.get(1)?.padStart(2, '0')

    /** Map link for a Wrocław location name, or null when it is not a branch name. */
    fun wroclawBranch(name: String?): String? {
        val match = name?.let { BRANCH.find(it) } ?: return null
        val code = match.groupValues[1].padStart(2, '0')
        return WROCLAW_BRANCHES[code]
            ?: search("Miejska Biblioteka Publiczna Wrocław filia nr ${code.trimStart('0')}, ${match.groupValues[2].trim()}")
    }
}
