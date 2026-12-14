package com.example.locationlink

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

object LinkParser {

    /** Short note about where the last lookup ended; shown to the person when parsing fails. */
    @Volatile var lastDebug: String = ""

    private val urlRegex = Regex("""https?://[^\s<>"']+""")
    private val plainPair = Regex("""^\s*(-?\d{1,3}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$""")

    private val urlPatterns = listOf(
        Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)"""),
        Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)"""),
        Regex("""/place/(-?\d+\.\d+)(?:,|%2C|%2c)\+?(-?\d+\.\d+)"""),
        Regex("""[?&](?:q|ll|query|destination|daddr|center)=(-?\d+\.\d+)(?:,|%2C|%2c)\+?(-?\d+\.\d+)""")
    )

    // When a page has no coordinates in its URL they are often inside the page text.
    private val bodyPatterns = urlPatterns + listOf(
        Regex("""center=(-?\d+\.\d+)(?:,|%2C|%2c)(-?\d+\.\d+)"""),
        Regex("""\[null,null,(-?\d+\.\d+),(-?\d+\.\d+)\]""")
    )

    // Desktop first: it usually lands on a full google.com/maps/place/... address with coordinates.
    private val userAgents = listOf(
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    )

    /** Call off the main thread. Returns lat/lng or null (see lastDebug for why). */
    fun parse(input: String): Pair<Double, Double>? {
        lastDebug = ""
        plainPair.find(input)?.let {
            return validate(it.groupValues[1].toDouble(), it.groupValues[2].toDouble())
        }

        val start = urlRegex.find(input)?.value?.trimEnd('.', ',', ')', ']', '!', ';')
        if (start == null) {
            lastDebug = "no link found in the text"
            return null
        }
        extract(start)?.let { return it }

        for (ua in userAgents) {
            resolve(start, ua)?.let { return it }
        }
        return null
    }

    private fun resolve(start: String, ua: String): Pair<Double, Double>? {
        var url = start
        repeat(8) {
            val c = try {
                URL(url).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                lastDebug = "bad link"
                return null
            }
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("User-Agent", ua)
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                val code = c.responseCode
                val loc = c.getHeaderField("Location")

                if (code in 300..399 && loc != null) {
                    if (!loc.startsWith("http") && loc.contains("://")) {
                        lastDebug = "redirect to app link: " + short(loc)
                        return extract(loc)
                    }
                    url = if (loc.startsWith("http")) loc else URL(URL(url), loc).toString()
                    unwrapConsent(url)?.let { url = it }
                    lastDebug = "redirect -> " + short(url)
                    extract(url)?.let { return it }
                } else {
                    lastDebug = "HTTP $code at " + short(url)
                    extract(url)?.let { return it }
                    if (code == 200) {
                        val body = c.inputStream.bufferedReader().use { it.readText().take(600_000) }
                        extract(body, bodyPatterns)?.let { return it }
                        lastDebug += " (page has no coordinates)"
                    }
                    return null
                }
            } catch (e: Exception) {
                lastDebug = "network error: " + e.javaClass.simpleName
                return null
            } finally {
                c.disconnect()
            }
        }
        return null
    }

    private fun unwrapConsent(url: String): String? {
        if (!url.contains("consent.google.")) return null
        val m = Regex("""[?&]continue=([^&]+)""").find(url) ?: return null
        return try { URLDecoder.decode(m.groupValues[1], "UTF-8") } catch (_: Exception) { null }
    }

    private fun extract(text: String, patterns: List<Regex> = urlPatterns): Pair<Double, Double>? {
        val candidates = mutableListOf(text)
        try { candidates.add(URLDecoder.decode(text, "UTF-8")) } catch (_: Exception) {}
        for (t in candidates) {
            for (p in patterns) {
                val m = p.find(t) ?: continue
                validate(m.groupValues[1].toDouble(), m.groupValues[2].toDouble())?.let { return it }
            }
        }
        return null
    }

    private fun short(s: String) = if (s.length > 110) s.take(110) + "…" else s

    private fun validate(lat: Double, lng: Double): Pair<Double, Double>? =
        if (lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)) lat to lng else null
}
