package com.sourcvpn.app.core

import com.google.gson.JsonParser
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.util.CountryDetector
import com.sourcvpn.app.vpn.VpnStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class ExitLocationInfo(
    val countryCode: String,
    val countryNameFa: String,
    val flagEmoji: String,
    val cityRaw: String,
    val cityNameFa: String
) {
    /**
     * Normalized key used as the Static IP stability criterion (Country + City).
     */
    val locationKey: String
        get() {
            val c = countryCode.trim().uppercase()
            val cityNorm = cityRaw.trim().lowercase().replace(Regex("\\s+"), " ")
            return if (cityNorm.isNotBlank()) "$c|$cityNorm" else c
        }

    /**
     * User-facing display without showing raw IP address: e.g. "🇩🇪 آلمان · فرانکفورت"
     */
    val displayFa: String
        get() = buildString {
            append(flagEmoji)
            append(" ")
            append(countryNameFa)
            if (cityNameFa.isNotBlank()) {
                append(" · ")
                append(cityNameFa)
            }
        }
}

/**
 * Resolves the verified exit Country + City through the active Xray HTTP proxy (or direct),
 * using multiple redundant HTTPS geo endpoints so it stays fast and reliable.
 * Raw IP addresses are never exposed in the UI — Country + City is used as both display and Static IP criterion.
 */
object ExitLocationResolver {

    private val cityPersianMap: Map<String, String> = mapOf(
        "frankfurt" to "فرانکفورت",
        "frankfurt am main" to "فرانکفورت",
        "falkenstein" to "فالکنشتاین",
        "nuremberg" to "نورنبرگ",
        "nuernberg" to "نورنبرگ",
        "munich" to "مونیخ",
        "berlin" to "برلین",
        "dusseldorf" to "دوسلدورف",
        "düsseldorf" to "دوسلدورف",
        "hamburg" to "هامبورگ",
        "cologne" to "کلن",
        "stuttgart" to "اشتوتگارت",
        "amsterdam" to "آمستردام",
        "rotterdam" to "روتردام",
        "the hague" to "لاهه",
        "utrecht" to "اوترخت",
        "haarlem" to "هارلم",
        "helsinki" to "هلسینکی",
        "espoo" to "اسپو",
        "tuusula" to "توسولا",
        "istanbul" to "استانبول",
        "ankara" to "آنکارا",
        "izmir" to "ازمیر",
        "bursa" to "بورسا",
        "antalya" to "آنتالیا",
        "london" to "لندن",
        "manchester" to "منچستر",
        "birmingham" to "بیرمنگام",
        "paris" to "پاریس",
        "strasbourg" to "استراسبورگ",
        "marseille" to "مارسی",
        "lyon" to "لیون",
        "roubaix" to "روبه",
        "gravelines" to "گراولین",
        "dubai" to "دبی",
        "abu dhabi" to "ابوظبی",
        "fujairah" to "فجیره",
        "sharjah" to "شارجه",
        "stockholm" to "استکهلم",
        "gothenburg" to "گوتنبرگ",
        "zurich" to "زوریخ",
        "zürich" to "زوریخ",
        "geneva" to "ژنو",
        "basel" to "بازل",
        "vienna" to "وین",
        "warsaw" to "ورشو",
        "krakow" to "کراکوف",
        "milan" to "میلان",
        "rome" to "رم",
        "madrid" to "مادرید",
        "barcelona" to "بارسلونا",
        "new york" to "نیویورک",
        "los angeles" to "لس‌آنجلس",
        "ashburn" to "اشبرن",
        "dallas" to "دالاس",
        "miami" to "میامی",
        "chicago" to "شیکاگو",
        "seattle" to "سیاتل",
        "san jose" to "سن‌خوزه",
        "san francisco" to "سان‌فرانسیسکو",
        "atlanta" to "آتلانتا",
        "newark" to "نیوآرک",
        "toronto" to "تورنتو",
        "montreal" to "مونترال",
        "vancouver" to "ونکوور",
        "singapore" to "سنگاپور",
        "tokyo" to "توکیو",
        "osaka" to "اوساکا",
        "sydney" to "سیدنی",
        "melbourne" to "ملبورن",
        "moscow" to "مسکو",
        "saint petersburg" to "سن‌پترزبورگ",
        "yerevan" to "ایروان",
        "tbilisi" to "تفلیس",
        "bucharest" to "بخارست",
        "prague" to "پراگ",
        "luxembourg" to "لوکزامبورگ",
        "manama" to "منامه",
        "doha" to "دوحه",
        "muscat" to "مسقط",
        "oslo" to "اسلو",
        "copenhagen" to "کپنهاگ",
        "brussels" to "بروکسل",
        "sofia" to "صوفیه",
        "budapest" to "بوداپست",
        "athens" to "آتن",
        "tehran" to "تهران",
        "mashhad" to "مشهد",
        "isfahan" to "اصفهان",
        "shiraz" to "شیراز",
        "tabriz" to "تبریز"
    )

    // Cloudflare edge IATA airport codes fallback (from /cdn-cgi/trace colo=)
    private val cloudflareColoToCity: Map<String, String> = mapOf(
        "FRA" to "Frankfurt",
        "DUS" to "Dusseldorf",
        "MUC" to "Munich",
        "TXL" to "Berlin",
        "BER" to "Berlin",
        "HAM" to "Hamburg",
        "AMS" to "Amsterdam",
        "HEL" to "Helsinki",
        "IST" to "Istanbul",
        "ESB" to "Ankara",
        "ADB" to "Izmir",
        "LHR" to "London",
        "MAN" to "Manchester",
        "CDG" to "Paris",
        "MRS" to "Marseille",
        "DXB" to "Dubai",
        "ARN" to "Stockholm",
        "ZRH" to "Zurich",
        "GVA" to "Geneva",
        "VIE" to "Vienna",
        "WAW" to "Warsaw",
        "MXP" to "Milan",
        "FCO" to "Rome",
        "MAD" to "Madrid",
        "BCN" to "Barcelona",
        "EWR" to "New York",
        "JFK" to "New York",
        "LAX" to "Los Angeles",
        "IAD" to "Ashburn",
        "DFW" to "Dallas",
        "MIA" to "Miami",
        "ORD" to "Chicago",
        "SEA" to "Seattle",
        "SJC" to "San Jose",
        "YYZ" to "Toronto",
        "YUL" to "Montreal",
        "SIN" to "Singapore",
        "NRT" to "Tokyo",
        "SYD" to "Sydney",
        "DME" to "Moscow",
        "EVN" to "Yerevan",
        "TBS" to "Tbilisi",
        "OTP" to "Bucharest",
        "PRG" to "Prague",
        "LUX" to "Luxembourg",
        "BAH" to "Manama",
        "DOH" to "Doha",
        "MCT" to "Muscat",
        "OSL" to "Oslo",
        "CPH" to "Copenhagen",
        "BRU" to "Brussels",
        "SOF" to "Sofia",
        "BUD" to "Budapest",
        "ATH" to "Athens"
    )

    fun translateCityToFa(cityRaw: String): String {
        val clean = cityRaw.trim()
        if (clean.isEmpty()) return ""
        val lower = clean.lowercase()
        cityPersianMap[lower]?.let { return it }
        val base = lower.substringBefore('/').substringBefore(',').trim().trimEnd('.')
        cityPersianMap[base]?.let { return it }
        return clean
    }

    fun formatLocalizedExitLocation(
        countryCode: String?,
        cityRaw: String?,
        fallbackDisplayFa: String?,
        language: AppLanguage
    ): String {
        if (language == AppLanguage.FA) return fallbackDisplayFa.orEmpty()
        val cc = countryCode?.trim()?.uppercase().orEmpty()
        if (cc.isBlank() || cc == "UN") return fallbackDisplayFa.orEmpty()
        val info = CountryDetector.byIsoCode(cc)
        val countryName = CountryDetector.localizedName(cc, info.nameFa, language)
        val cleanCity = cityRaw?.trim().orEmpty()
        return buildString {
            append(info.flag)
            append(" ")
            append(countryName)
            if (cleanCity.isNotBlank()) {
                append(" · ")
                append(cleanCity)
            }
        }
    }

    fun buildLocationInfo(countryCode: String, cityRaw: String): ExitLocationInfo {
        val country = CountryDetector.byIsoCode(countryCode)
        val cleanCity = cityRaw.trim()
        return ExitLocationInfo(
            countryCode = country.code,
            countryNameFa = country.nameFa,
            flagEmoji = country.flag,
            cityRaw = cleanCity,
            cityNameFa = translateCityToFa(cleanCity)
        )
    }

    suspend fun resolve(viaLocalProxy: Boolean): ExitLocationInfo? = withContext(Dispatchers.IO) {
        val client = buildClient(viaLocalProxy)
        try {
            // 1. Primary: ipwho.is (HTTPS JSON with accurate country_code + city)
            queryIpWhoIs(client)?.let { return@withContext it }
            // 2. Fallback 1: ipinfo.io/json
            queryIpInfo(client)?.let { return@withContext it }
            // 3. Fallback 2: ipapi.co/json
            queryIpApiCo(client)?.let { return@withContext it }
            // 4. Fallback 3: Cloudflare /cdn-cgi/trace (loc + colo)
            queryCloudflareTrace(client)?.let { return@withContext it }
            null
        } finally {
            client.connectionPool.evictAll()
        }
    }

    private fun buildClient(viaLocalProxy: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
        if (viaLocalProxy) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", VpnStateHolder.activeLocalHttpPort)))
        }
        return builder.build()
    }

    private fun queryIpWhoIs(client: OkHttpClient): ExitLocationInfo? {
        return try {
            val req = Request.Builder()
                .url("https://ipwho.is/?fields=success,country_code,city")
                .header("User-Agent", "SourcVPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                if (obj.has("success") && !obj.get("success").asBoolean) return null
                val cc = obj.get("country_code")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val city = obj.get("city")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                if (cc.isBlank()) null else buildLocationInfo(cc, city)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryIpInfo(client: OkHttpClient): ExitLocationInfo? {
        return try {
            val req = Request.Builder()
                .url("https://ipinfo.io/json")
                .header("User-Agent", "SourcVPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                val cc = obj.get("country")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val city = obj.get("city")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                if (cc.isBlank()) null else buildLocationInfo(cc, city)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryIpApiCo(client: OkHttpClient): ExitLocationInfo? {
        return try {
            val req = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("User-Agent", "SourcVPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                val cc = obj.get("country_code")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val city = obj.get("city")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                if (cc.isBlank()) null else buildLocationInfo(cc, city)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryCloudflareTrace(client: OkHttpClient): ExitLocationInfo? {
        return try {
            val req = Request.Builder()
                .url("https://1.1.1.1/cdn-cgi/trace")
                .header("User-Agent", "SourcVPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                var loc = ""
                var colo = ""
                body.lineSequence().forEach { line ->
                    if (line.startsWith("loc=")) loc = line.substringAfter("loc=").trim()
                    if (line.startsWith("colo=")) colo = line.substringAfter("colo=").trim().uppercase()
                }
                if (loc.isBlank()) return null
                val city = cloudflareColoToCity[colo].orEmpty()
                buildLocationInfo(loc, city)
            }
        } catch (_: Exception) {
            null
        }
    }
}
