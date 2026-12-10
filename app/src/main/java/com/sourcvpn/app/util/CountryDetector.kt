package com.sourcvpn.app.util

import com.sourcvpn.app.data.model.AppLanguage
import java.util.Locale

/**
 * Detects country flag, ISO code, and localized country name from server remarks or addresses.
 */
object CountryDetector {

    data class CountryInfo(
        val code: String,
        val nameFa: String,
        val flag: String
    )

    private data class CountryRule(
        val info: CountryInfo,
        val keywords: List<String>
    )

    private val rules = listOf(
        CountryRule(CountryInfo("DE", "آلمان", "🇩🇪"), listOf("🇩🇪", "germany", "deutschland", "frankfurt", "falkenstein", "nuremberg", "hetzner", "آلمان", "المان", "فرانکفورت")),
        CountryRule(CountryInfo("NL", "هلند", "🇳🇱"), listOf("🇳🇱", "netherlands", "holland", "amsterdam", "هلند", "آمستردام")),
        CountryRule(CountryInfo("FI", "فنلاند", "🇫🇮"), listOf("🇫🇮", "finland", "helsinki", "فنلاند", "هلسینکی")),
        CountryRule(CountryInfo("TR", "ترکیه", "🇹🇷"), listOf("🇹🇷", "turkey", "turkiye", "istanbul", "ankara", "ترکیه", "استانبول")),
        CountryRule(CountryInfo("US", "آمریکا", "🇺🇸"), listOf("🇺🇸", "united states", "usa", "america", "new york", "los angeles", "dallas", "miami", "chicago", "ashburn", "آمریکا", "امریکا")),
        CountryRule(CountryInfo("GB", "انگلستان", "🇬🇧"), listOf("🇬🇧", "united kingdom", "britain", "england", "london", "انگلستان", "انگلیس", "لندن")),
        CountryRule(CountryInfo("FR", "فرانسه", "🇫🇷"), listOf("🇫🇷", "france", "paris", "strasbourg", "فرانسه", "پاریس")),
        CountryRule(CountryInfo("AE", "امارات", "🇦🇪"), listOf("🇦🇪", "emirates", "uae", "dubai", "امارات", "دبی")),
        CountryRule(CountryInfo("SE", "سوئد", "🇸🇪"), listOf("🇸🇪", "sweden", "stockholm", "سوئد", "استکهلم")),
        CountryRule(CountryInfo("CH", "سوئیس", "🇨🇭"), listOf("🇨🇭", "switzerland", "zurich", "سوئیس", "سوییس")),
        CountryRule(CountryInfo("CA", "کانادا", "🇨🇦"), listOf("🇨🇦", "canada", "toronto", "montreal", "کانادا")),
        CountryRule(CountryInfo("SG", "سنگاپور", "🇸🇬"), listOf("🇸🇬", "singapore", "سنگاپور")),
        CountryRule(CountryInfo("JP", "ژاپن", "🇯🇵"), listOf("🇯🇵", "japan", "tokyo", "ژاپن", "توکیو")),
        CountryRule(CountryInfo("PL", "لهستان", "🇵🇱"), listOf("🇵🇱", "poland", "warsaw", "لهستان")),
        CountryRule(CountryInfo("IT", "ایتالیا", "🇮🇹"), listOf("🇮🇹", "italy", "milan", "rome", "ایتالیا")),
        CountryRule(CountryInfo("ES", "اسپانیا", "🇪🇸"), listOf("🇪🇸", "spain", "madrid", "اسپانیا")),
        CountryRule(CountryInfo("AT", "اتریش", "🇦🇹"), listOf("🇦🇹", "austria", "vienna", "اتریش")),
        CountryRule(CountryInfo("RU", "روسیه", "🇷🇺"), listOf("🇷🇺", "russia", "moscow", "روسیه")),
        CountryRule(CountryInfo("AM", "ارمنستان", "🇦🇲"), listOf("🇦🇲", "armenia", "yerevan", "ارمنستان")),
        CountryRule(CountryInfo("GE", "گرجستان", "🇬🇪"), listOf("🇬🇪", "georgia", "tbilisi", "گرجستان")),
        CountryRule(CountryInfo("BH", "بحرین", "🇧🇭"), listOf("🇧🇭", "bahrain", "بحرین")),
        CountryRule(CountryInfo("QA", "قطر", "🇶🇦"), listOf("🇶🇦", "qatar", "doha", "قطر")),
        CountryRule(CountryInfo("OM", "عمان", "🇴🇲"), listOf("🇴🇲", "oman", "muscat", "عمان")),
        CountryRule(CountryInfo("AU", "استرالیا", "🇦🇺"), listOf("🇦🇺", "australia", "sydney", "استرالیا")),
        CountryRule(CountryInfo("NO", "نروژ", "🇳🇴"), listOf("🇳🇴", "norway", "oslo", "نروژ")),
        CountryRule(CountryInfo("DK", "دانمارک", "🇩🇰"), listOf("🇩🇰", "denmark", "دانمارک")),
        CountryRule(CountryInfo("CZ", "چک", "🇨🇿"), listOf("🇨🇿", "czech", "prague", "چک")),
        CountryRule(CountryInfo("RO", "رومانی", "🇷🇴"), listOf("🇷🇴", "romania", "bucharest", "رومانی")),
        CountryRule(CountryInfo("LU", "لوکزامبورگ", "🇱🇺"), listOf("🇱🇺", "luxembourg", "لوکزامبورگ")),
        CountryRule(CountryInfo("IR", "ایران", "🇮🇷"), listOf("🇮🇷", "iran", "tehran", "ایران", "تهران"))
    )

    private val isoCodeMap: Map<String, CountryInfo> = rules.associate { it.info.code to it.info }

    // Boundary-aware two-letter code matching (e.g. "DE-01", "[NL]", "TR 2", "de.domain.com")
    private val isoTokenRegex = Regex("""(?:^|[^a-zA-Z])([A-Z]{2})(?:$|[^a-zA-Z0-9]|[0-9])""")

    fun detect(remark: String, address: String = ""): CountryInfo {
        val combined = "$remark $address"
        val lower = combined.lowercase()

        // 1. Flag emoji or full keyword match
        for (rule in rules) {
            if (rule.keywords.any { lower.contains(it) }) {
                return rule.info
            }
        }

        // 2. Regional indicator flag emoji pair fallback
        val flagPair = extractFlagIsoCode(remark)
        if (flagPair != null) {
            isoCodeMap[flagPair]?.let { return it }
            return CountryInfo(flagPair, flagPair, isoToFlagEmoji(flagPair))
        }

        // 3. Two-letter ISO token in uppercase remark or host prefix
        val upperRemark = remark.uppercase()
        for (match in isoTokenRegex.findAll(upperRemark)) {
            val code = match.groupValues[1]
            // Avoid common non-country tokens like WS, IP, V2, X2
            if (code == "IP" || code == "WS" || code == "IR" && !lower.contains("iran")) continue
            isoCodeMap[code]?.let { return it }
        }

        // 4. TLD or subdomain prefix hint
        val lowerAddr = address.lowercase()
        for (entry in isoCodeMap) {
            val codeLower = entry.key.lowercase()
            if (lowerAddr.startsWith("$codeLower.") || lowerAddr.startsWith("$codeLower-") ||
                lowerAddr.endsWith(".$codeLower")
            ) {
                return entry.value
            }
        }

        return CountryInfo("UN", "نامشخص", "🌐")
    }

    fun byIsoCode(code: String?): CountryInfo {
        if (code.isNullOrBlank()) return CountryInfo("UN", "نامشخص", "🌐")
        val upper = code.trim().uppercase()
        return isoCodeMap[upper] ?: CountryInfo(upper, upper, isoToFlagEmoji(upper))
    }

    fun localizedName(code: String?, fallbackFa: String, language: AppLanguage): String {
        if (language == AppLanguage.FA) return fallbackFa
        val upper = code?.trim()?.uppercase().orEmpty()
        if (upper.isBlank() || upper == "UN") {
            return if (language == AppLanguage.RU) "Неизвестно" else "Unknown"
        }
        return try {
            val targetLocale = if (language == AppLanguage.RU) Locale("ru") else Locale.ENGLISH
            val name = Locale("", upper).getDisplayCountry(targetLocale)
            name.ifBlank { upper }
        } catch (_: Throwable) {
            upper
        }
    }

    private fun extractFlagIsoCode(text: String): String? {
        val cps = text.codePoints().toArray()
        for (i in 0 until cps.size - 1) {
            val a = cps[i]
            val b = cps[i + 1]
            if (a in 0x1F1E6..0x1F1FF && b in 0x1F1E6..0x1F1FF) {
                val c1 = ('A'.code + (a - 0x1F1E6)).toChar()
                val c2 = ('A'.code + (b - 0x1F1E6)).toChar()
                return "$c1$c2"
            }
        }
        return null
    }

    private fun isoToFlagEmoji(iso: String): String {
        if (iso.length != 2) return "🌐"
        val first = Character.toChars(0x1F1E6 + (iso[0].uppercaseChar().code - 'A'.code))
        val second = Character.toChars(0x1F1E6 + (iso[1].uppercaseChar().code - 'A'.code))
        return String(first) + String(second)
    }
}
