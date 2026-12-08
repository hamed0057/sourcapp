package com.sourcvpn.app.core

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.util.CountryDetector
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

data class ParsedSubscriptionHeaders(
    val title: String? = null,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val hasQuotaInfo: Boolean = false,
    val expireTimestampSeconds: Long = 0L,
    val updateIntervalHours: Int? = null,
    val renewUrl: String? = null,
    val supportUrl: String? = null,
    val isStaticIpHint: Boolean = false
)

sealed class ImportPayload {
    data class SubscriptionLink(
        val url: String,
        val suggestedName: String? = null,
        val renewUrl: String? = null,
        val isStaticIp: Boolean = false
    ) : ImportPayload()

    data class DirectConfigs(
        val configs: List<ServerConfig>
    ) : ImportPayload()

    data class Invalid(val reasonFa: String) : ImportPayload()
}

object ConfigParser {

    private val embeddedUriRegex = Regex(
        """(vless|vmess|trojan|ss|hy2|hysteria2|wireguard|wg|socks|socks5|http-proxy|https-proxy)://[^\s]+""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeSubscriptionUrl(rawUrl: String): String {
        return rawUrl.trim().removeSuffix("/")
    }

    /**
     * Parses any user input: clipboard text, QR scan result, deep link, WireGuard .conf, or Xray JSON.
     */
    fun parseImportInput(rawInput: String, standaloneSubId: String = STANDALONE_SUB_ID): ImportPayload {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ImportPayload.Invalid("متن واردشده خالی است.")
        }

        // 1. Deep links: sourcvpn://, v2box://, v2rayng://, hiddify://
        val lower = trimmed.lowercase()
        if (lower.startsWith("sourcvpn://") ||
            lower.startsWith("v2box://") ||
            lower.startsWith("v2rayng://") ||
            lower.startsWith("hiddify://")
        ) {
            return parseAppDeepLink(trimmed, standaloneSubId)
        }

        // 2. Single HTTP(S) subscription URL (unless it's explicitly an HTTP proxy URI with user:pass@host:port and no path)
        if ((lower.startsWith("http://") || lower.startsWith("https://")) && !trimmed.contains("\n")) {
            val cleanUrl = trimmed.split(Regex("\\s+")).first()
            val asProxy = tryParseHttpProxyIfExplicit(cleanUrl, standaloneSubId)
            if (asProxy != null) {
                return ImportPayload.DirectConfigs(listOf(asProxy))
            }
            return ImportPayload.SubscriptionLink(
                url = cleanUrl,
                isStaticIp = detectStaticIpHint(cleanUrl)
            )
        }

        // 3. Direct configs (URIs, Base64 bundle, WireGuard .conf INI, or Xray JSON)
        val parsedConfigs = parseSubscriptionBody(trimmed, standaloneSubId)
        if (parsedConfigs.isNotEmpty()) {
            return ImportPayload.DirectConfigs(parsedConfigs)
        }

        // 4. Embedded config URIs inside a copied message
        val configMatch = embeddedUriRegex
            .findAll(trimmed)
            .mapNotNull { parseSingleUri(it.value.trimEnd('.', ',', ')', ']', '>', '"', '\''), standaloneSubId) }
            .toList()
        if (configMatch.isNotEmpty()) {
            return ImportPayload.DirectConfigs(configMatch)
        }

        // 5. Embedded http(s) subscription link inside a copied message
        val urlMatch = Regex("""https?://[^\s]+""").find(trimmed)
        if (urlMatch != null) {
            val foundUrl = urlMatch.value.trimEnd('.', ',', ')', ']', '>', '"', '\'')
            return ImportPayload.SubscriptionLink(
                url = foundUrl,
                isStaticIp = detectStaticIpHint(trimmed)
            )
        }

        return ImportPayload.Invalid(
            "لینک اشتراک یا کانفیگ معتبر (VLESS / VMess / Trojan / Hysteria2 / WireGuard / Shadowsocks / SOCKS / JSON) شناسایی نشد."
        )
    }

    private fun parseAppDeepLink(deepLink: String, standaloneSubId: String): ImportPayload {
        return try {
            val uri = URI(deepLink)
            val params = parseQueryParams(uri.rawQuery.orEmpty())
            val rawUrlParam = params["url"] ?: params["sub"] ?: params["config"] ?: params["link"]
            val nameParam = params["name"] ?: params["title"] ?: params["remark"]
            val renewParam = params["renew"] ?: params["renew_url"] ?: params["bot"]
            val staticFlag = params["static_ip"] ?: params["static"] ?: params["fixed_ip"]
            val isStatic = staticFlag == "1" || staticFlag.equals("true", ignoreCase = true) ||
                detectStaticIpHint(nameParam.orEmpty() + " " + rawUrlParam.orEmpty())

            if (!rawUrlParam.isNullOrBlank()) {
                val decoded = rawUrlParam.trim()
                val decodedLower = decoded.lowercase()
                if (decodedLower.startsWith("http://") || decodedLower.startsWith("https://")) {
                    return ImportPayload.SubscriptionLink(
                        url = decoded,
                        suggestedName = nameParam?.takeIf { it.isNotBlank() },
                        renewUrl = renewParam?.takeIf { it.isNotBlank() },
                        isStaticIp = isStatic
                    )
                }
                val direct = parseSubscriptionBody(decoded, standaloneSubId)
                if (direct.isNotEmpty()) {
                    return ImportPayload.DirectConfigs(direct)
                }
            }

            val fragment = uri.fragment?.let { safeUrlDecode(it) }
            if (!fragment.isNullOrBlank()) {
                val direct = parseSubscriptionBody(fragment, standaloneSubId)
                if (direct.isNotEmpty()) return ImportPayload.DirectConfigs(direct)
            }

            ImportPayload.Invalid("لینک ورودی فاقد آدرس اشتراک یا کانفیگ معتبر بود.")
        } catch (_: Exception) {
            ImportPayload.Invalid("ساختار لینک ورودی معتبر نیست.")
        }
    }

    /**
     * Parses 3x-ui (Sanaei) / Marzban / Hiddify / V2Box compatible HTTP response headers.
     */
    fun parseSubscriptionHeaders(headers: Map<String, String>): ParsedSubscriptionHeaders {
        val lowerMap = headers.entries.associate { it.key.lowercase() to it.value }

        var upload = 0L
        var download = 0L
        var total = 0L
        var expire = 0L
        var hasQuota = false

        val userInfo = lowerMap["subscription-userinfo"]
        if (!userInfo.isNullOrBlank()) {
            hasQuota = true
            userInfo.split(";").forEach { part ->
                val kv = part.trim().split("=", limit = 2)
                if (kv.size == 2) {
                    val key = kv[0].trim().lowercase()
                    val numVal = kv[1].trim().toDoubleOrNull()?.toLong() ?: 0L
                    when (key) {
                        "upload" -> upload = numVal.coerceAtLeast(0L)
                        "download" -> download = numVal.coerceAtLeast(0L)
                        "total" -> total = numVal.coerceAtLeast(0L)
                        "expire" -> expire = numVal.coerceAtLeast(0L)
                    }
                }
            }
        }

        val rawTitle = lowerMap["profile-title"]
            ?: extractFilenameFromContentDisposition(lowerMap["content-disposition"])
        val decodedTitle = decodeProfileTitle(rawTitle)

        val updateInterval = lowerMap["profile-update-interval"]?.trim()?.toIntOrNull()
            ?.coerceIn(1, 168)

        val renewUrl = lowerMap["renew-url"]
            ?: lowerMap["subscription-renew-url"]
            ?: lowerMap["profile-web-page-url"]
            ?: lowerMap["web-page-url"]

        val supportUrl = lowerMap["support-url"]

        val staticHeader = lowerMap["x-static-ip"] ?: lowerMap["static-ip"]
        val isStaticHint = staticHeader.equals("true", ignoreCase = true) ||
            staticHeader == "1" ||
            detectStaticIpHint(decodedTitle.orEmpty())

        return ParsedSubscriptionHeaders(
            title = decodedTitle?.takeIf { it.isNotBlank() },
            uploadBytes = upload,
            downloadBytes = download,
            totalBytes = total,
            hasQuotaInfo = hasQuota,
            expireTimestampSeconds = expire,
            updateIntervalHours = updateInterval,
            renewUrl = renewUrl?.trim()?.takeIf { it.isNotBlank() },
            supportUrl = supportUrl?.trim()?.takeIf { it.isNotBlank() },
            isStaticIpHint = isStaticHint
        )
    }

    internal fun decodeProfileTitle(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("base64:", ignoreCase = true)) {
            val b64 = trimmed.substringAfter(":").trim()
            val decoded = decodeBase64Flexible(b64)
            if (!decoded.isNullOrBlank()) return decoded.trim()
        }
        return safeUrlDecode(trimmed).trim()
    }

    private fun extractFilenameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utf8Match = Regex("""filename\*=UTF-8''([^;\s]+)""", RegexOption.IGNORE_CASE).find(header)
        if (utf8Match != null) return safeUrlDecode(utf8Match.groupValues[1])
        val plainMatch = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(header)
        return plainMatch?.groupValues?.get(1)?.trim()
    }

    /**
     * Parses raw subscription body:
     * - Full Xray JSON config or JSON array of configs
     * - WireGuard INI (.conf) text
     * - Plain newline-separated URIs (all supported protocols)
     * - Base64-encoded bundle of any of the above
     */
    fun parseSubscriptionBody(rawBody: String, subscriptionId: String): List<ServerConfig> {
        val cleaned = rawBody.trim().removePrefix("\uFEFF")
        if (cleaned.isEmpty()) return emptyList()

        // 1. Raw JSON config or JSON array (Xray JSON / Hiddify JSON subscription)
        if (cleaned.startsWith("{") || cleaned.startsWith("[")) {
            val jsonConfigs = parseXrayJsonConfigs(cleaned, subscriptionId)
            if (jsonConfigs.isNotEmpty()) return deduplicateIds(jsonConfigs)
        }

        // 2. WireGuard INI .conf format
        if (cleaned.contains("[Interface]", ignoreCase = true) && cleaned.contains("[Peer]", ignoreCase = true)) {
            val wgIni = parseWireGuardIni(cleaned, subscriptionId)
            if (wgIni != null) return listOf(wgIni)
        }

        // 3. Plain newline-separated scheme URIs
        val directLines = splitAndParseLines(cleaned, subscriptionId)
        if (directLines.isNotEmpty()) return directLines

        // 4. Base64-encoded bundle (standard in 3x-ui / Marzban / v2ray subscriptions)
        val decoded = decodeBase64Flexible(cleaned)?.trim()?.removePrefix("\uFEFF")
        if (!decoded.isNullOrBlank()) {
            if (decoded.startsWith("{") || decoded.startsWith("[")) {
                val jsonConfigs = parseXrayJsonConfigs(decoded, subscriptionId)
                if (jsonConfigs.isNotEmpty()) return deduplicateIds(jsonConfigs)
            }
            if (decoded.contains("[Interface]", ignoreCase = true) && decoded.contains("[Peer]", ignoreCase = true)) {
                val wgIni = parseWireGuardIni(decoded, subscriptionId)
                if (wgIni != null) return listOf(wgIni)
            }
            val decodedLines = splitAndParseLines(decoded, subscriptionId)
            if (decodedLines.isNotEmpty()) return decodedLines
        }

        return emptyList()
    }

    private fun splitAndParseLines(text: String, subscriptionId: String): List<ServerConfig> {
        val results = mutableListOf<ServerConfig>()
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .forEach { line ->
                val parsed = parseSingleUri(line, subscriptionId)
                    ?: tryParseHttpProxyIfExplicit(line, subscriptionId)
                if (parsed != null) {
                    results.add(parsed)
                }
            }
        return deduplicateIds(results)
    }

    private fun deduplicateIds(configs: List<ServerConfig>): List<ServerConfig> {
        val results = mutableListOf<ServerConfig>()
        val seenIds = mutableSetOf<String>()
        for (cfg in configs) {
            var unique = cfg
            var suffix = 2
            while (!seenIds.add(unique.id)) {
                unique = cfg.copy(id = "${cfg.id}_$suffix")
                suffix++
            }
            results.add(unique)
        }
        return results
    }

    fun parseSingleUri(rawLine: String, subscriptionId: String = STANDALONE_SUB_ID): ServerConfig? {
        val line = rawLine.trim()
        val lower = line.lowercase()
        return when {
            lower.startsWith("vless://") -> parseVless(line, subscriptionId)
            lower.startsWith("vmess://") -> parseVmess(line, subscriptionId)
            lower.startsWith("trojan://") -> parseTrojan(line, subscriptionId)
            lower.startsWith("ss://") -> parseShadowsocks(line, subscriptionId)
            lower.startsWith("hysteria2://") || lower.startsWith("hy2://") -> parseHysteria2(line, subscriptionId)
            lower.startsWith("wireguard://") || lower.startsWith("wg://") -> parseWireGuard(line, subscriptionId)
            lower.startsWith("socks://") || lower.startsWith("socks5://") -> parseSocks(line, subscriptionId)
            lower.startsWith("http-proxy://") || lower.startsWith("https-proxy://") -> parseHttpProxy(line, subscriptionId)
            else -> null
        }
    }

    private fun normalizeNetwork(raw: String?): String {
        return when (raw.orEmpty().trim().lowercase()) {
            "", "raw", "tcp" -> "tcp"
            "splithttp", "xhttp" -> "xhttp"
            "mkcp", "kcp" -> "kcp"
            "websocket", "ws" -> "ws"
            "http2", "h2" -> "h2"
            else -> raw.orEmpty().trim().lowercase()
        }
    }

    private fun isTruthFlag(value: String?): Boolean {
        val v = value?.trim()?.lowercase() ?: return false
        return v == "1" || v == "true" || v == "yes"
    }

    private fun parseVless(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val withoutScheme = rawUri.substring("vless://".length)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""

            val queryIdx = beforeHash.indexOf('?')
            val authority = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""

            val atIdx = authority.lastIndexOf('@')
            if (atIdx <= 0) return null
            val uuid = safeUrlDecode(authority.substring(0, atIdx)).trim()
            val hostPort = authority.substring(atIdx + 1).trim()
            val (address, port) = parseHostPort(hostPort) ?: return null

            val params = parseQueryParams(queryStr)
            val security = (params["security"] ?: "none").lowercase().ifBlank { "none" }
            val network = normalizeNetwork(params["type"])
            val headerType = (params["headerType"] ?: params["headertype"] ?: "none").lowercase()
            val flow = params["flow"].orEmpty()
            val encryption = (params["encryption"] ?: "none").ifBlank { "none" }
            val host = params["host"].orEmpty()
            val rawPath = params["path"].orEmpty()
            val seed = params["seed"].orEmpty()
            val path = if (network == "kcp" && rawPath.isBlank()) seed else rawPath
            val sni = params["sni"] ?: params["serverName"] ?: ""
            val fp = params["fp"] ?: if (security == "reality") "chrome" else ""
            val alpn = params["alpn"].orEmpty()
            val pbk = params["pbk"].orEmpty()
            val sid = params["sid"].orEmpty()
            val spx = params["spx"].orEmpty()
            val ech = params["ech"].orEmpty()
            val extra = params["extra"].orEmpty()
            val serviceName = params["serviceName"] ?: params["servicename"] ?: path.trimStart('/')
            val modeParam = params["mode"].orEmpty().ifBlank { if (network == "xhttp") "auto" else "gun" }
            val allowInsecure = isTruthFlag(params["allowInsecure"]) || isTruthFlag(params["insecure"])

            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)
            val summary = buildSecuritySummary(network, security, headerType)

            ServerConfig(
                id = stableServerId(subscriptionId, "vless", address, port, uuid, network, security, sni, pbk, path),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.VLESS,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = summary,
                uuid = uuid,
                encryption = encryption,
                flow = flow,
                network = network,
                headerType = headerType,
                host = host,
                path = path,
                security = security,
                sni = sni,
                fingerprint = fp,
                alpn = alpn,
                realityPublicKey = pbk,
                realityShortId = sid,
                realitySpiderX = spx,
                serviceName = serviceName,
                grpcMode = if (network == "grpc") modeParam else "gun",
                xhttpMode = if (network == "xhttp") modeParam else "auto",
                allowInsecure = allowInsecure,
                echConfigList = ech,
                xhttpExtra = extra
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVmess(rawUri: String, subscriptionId: String): ServerConfig? {
        val body = rawUri.substring("vmess://".length).trim()
        val decodedJson = decodeBase64Flexible(body)
        if (!decodedJson.isNullOrBlank() && decodedJson.trimStart().startsWith("{")) {
            return parseVmessJson(rawUri, decodedJson, subscriptionId)
        }
        return parseVmessUriFormat(rawUri, body, subscriptionId)
    }

    private fun parseVmessJson(rawUri: String, jsonText: String, subscriptionId: String): ServerConfig? {
        return try {
            val obj = JsonParser.parseString(jsonText).asJsonObject
            val address = obj.str("add").trim()
            val port = obj.intVal("port")
            val uuid = obj.str("id").trim()
            if (address.isBlank() || port <= 0 || uuid.isBlank()) return null

            val remark = obj.str("ps").trim().ifBlank { "$address:$port" }
            val aid = obj.intVal("aid", 0)
            val scy = obj.str("scy").ifBlank { obj.str("security").ifBlank { "auto" } }
            val network = normalizeNetwork(obj.str("net"))
            val headerType = obj.str("type").lowercase().ifBlank { "none" }
            val host = obj.str("host")
            val path = obj.str("path")
            val tlsRaw = obj.str("tls").lowercase()
            val security = if (tlsRaw == "tls" || tlsRaw == "xtls") "tls" else "none"
            val sni = obj.str("sni").ifBlank { host }
            val fp = obj.str("fp")
            val alpn = obj.str("alpn")
            val ech = obj.str("ech")
            val extra = obj.str("extra")
            val allowInsecure = isTruthFlag(obj.str("allowInsecure")) ||
                isTruthFlag(obj.str("insecure")) ||
                isTruthFlag(obj.str("skip-cert-verify"))

            val country = CountryDetector.detect(remark, address)
            val summary = buildSecuritySummary(network, security, headerType)

            ServerConfig(
                id = stableServerId(subscriptionId, "vmess", address, port, uuid, network, security, sni, "", path),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.VMESS,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = summary,
                uuid = uuid,
                alterId = aid,
                encryption = scy,
                network = network,
                headerType = headerType,
                host = host,
                path = path,
                security = security,
                sni = sni,
                fingerprint = fp,
                alpn = alpn,
                serviceName = if (network == "grpc") path.trimStart('/') else "",
                grpcMode = if (network == "grpc" && headerType == "multi") "multi" else "gun",
                allowInsecure = allowInsecure,
                echConfigList = ech,
                xhttpExtra = extra
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVmessUriFormat(rawUri: String, withoutScheme: String, subscriptionId: String): ServerConfig? {
        return try {
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""
            val queryIdx = beforeHash.indexOf('?')
            val authority = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""
            val atIdx = authority.lastIndexOf('@')
            if (atIdx <= 0) return null
            val uuid = safeUrlDecode(authority.substring(0, atIdx)).trim()
            val (address, port) = parseHostPort(authority.substring(atIdx + 1)) ?: return null
            val params = parseQueryParams(queryStr)

            val network = normalizeNetwork(params["type"] ?: params["net"])
            val securityRaw = (params["security"] ?: params["tls"] ?: "none").lowercase()
            val security = if (securityRaw == "tls") "tls" else "none"
            val host = params["host"].orEmpty()
            val path = params["path"] ?: params["seed"].orEmpty()
            val sni = params["sni"].orEmpty()
            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            ServerConfig(
                id = stableServerId(subscriptionId, "vmess", address, port, uuid, network, security, sni, "", path),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.VMESS,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = buildSecuritySummary(network, security, params["headerType"].orEmpty()),
                uuid = uuid,
                alterId = params["aid"]?.toIntOrNull() ?: 0,
                encryption = params["encryption"] ?: params["scy"] ?: "auto",
                network = network,
                headerType = params["headerType"] ?: "none",
                host = host,
                path = path,
                security = security,
                sni = sni,
                fingerprint = params["fp"].orEmpty(),
                alpn = params["alpn"].orEmpty(),
                serviceName = params["serviceName"].orEmpty(),
                allowInsecure = isTruthFlag(params["allowInsecure"]) || isTruthFlag(params["insecure"]),
                echConfigList = params["ech"].orEmpty(),
                xhttpExtra = params["extra"].orEmpty()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseTrojan(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val withoutScheme = rawUri.substring("trojan://".length)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""

            val queryIdx = beforeHash.indexOf('?')
            val authority = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""

            val atIdx = authority.lastIndexOf('@')
            if (atIdx <= 0) return null
            val password = safeUrlDecode(authority.substring(0, atIdx)).trim()
            val (address, port) = parseHostPort(authority.substring(atIdx + 1)) ?: return null

            val params = parseQueryParams(queryStr)
            val security = (params["security"] ?: "tls").lowercase().ifBlank { "tls" }
            val network = normalizeNetwork(params["type"])
            val host = params["host"].orEmpty()
            val path = params["path"] ?: params["seed"].orEmpty()
            val sni = params["sni"] ?: params["peer"] ?: address
            val modeParam = params["mode"].orEmpty().ifBlank { if (network == "xhttp") "auto" else "gun" }
            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            ServerConfig(
                id = stableServerId(subscriptionId, "trojan", address, port, password, network, security, sni, "", path),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.TROJAN,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = buildSecuritySummary(network, security, params["headerType"].orEmpty()),
                uuid = password,
                network = network,
                headerType = params["headerType"] ?: "none",
                host = host,
                path = path,
                security = security,
                sni = sni,
                fingerprint = params["fp"].orEmpty(),
                alpn = params["alpn"].orEmpty(),
                realityPublicKey = params["pbk"].orEmpty(),
                realityShortId = params["sid"].orEmpty(),
                realitySpiderX = params["spx"].orEmpty(),
                serviceName = params["serviceName"] ?: path.trimStart('/'),
                grpcMode = if (network == "grpc") modeParam else "gun",
                xhttpMode = if (network == "xhttp") modeParam else "auto",
                allowInsecure = isTruthFlag(params["allowInsecure"]) || isTruthFlag(params["insecure"]),
                echConfigList = params["ech"].orEmpty(),
                xhttpExtra = params["extra"].orEmpty()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseShadowsocks(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val withoutScheme = rawUri.substring("ss://".length)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""
            val queryIdx = beforeHash.indexOf('?')
            val beforeQuery = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""

            val method: String
            val password: String
            val address: String
            val port: Int

            val atIdx = beforeQuery.lastIndexOf('@')
            if (atIdx > 0) {
                val userInfoRaw = beforeQuery.substring(0, atIdx)
                val decodedUser = if (userInfoRaw.contains(':')) {
                    safeUrlDecode(userInfoRaw)
                } else {
                    decodeBase64Flexible(userInfoRaw) ?: return null
                }
                val colon = decodedUser.indexOf(':')
                if (colon <= 0) return null
                method = decodedUser.substring(0, colon)
                password = decodedUser.substring(colon + 1)
                val hp = parseHostPort(beforeQuery.substring(atIdx + 1)) ?: return null
                address = hp.first
                port = hp.second
            } else {
                val decodedFull = decodeBase64Flexible(beforeQuery) ?: return null
                val at2 = decodedFull.lastIndexOf('@')
                if (at2 <= 0) return null
                val userPart = decodedFull.substring(0, at2)
                val colon = userPart.indexOf(':')
                if (colon <= 0) return null
                method = userPart.substring(0, colon)
                password = userPart.substring(colon + 1)
                val hp = parseHostPort(decodedFull.substring(at2 + 1)) ?: return null
                address = hp.first
                port = hp.second
            }

            val params = parseQueryParams(queryStr)
            var network = normalizeNetwork(params["type"])
            var security = (params["security"] ?: "none").lowercase()
            var host = params["host"].orEmpty()
            var path = params["path"].orEmpty()
            var headerType = (params["headerType"] ?: "none").lowercase()
            val sni = params["sni"].orEmpty()

            // Optional SIP003 plugin hint (e.g., obfs=http or v2ray-plugin;mode=websocket;tls)
            val pluginRaw = params["plugin"].orEmpty()
            if (pluginRaw.isNotBlank()) {
                val pluginParts = pluginRaw.split(";").map { it.trim() }
                val pluginKv = pluginParts.mapNotNull {
                    val i = it.indexOf('=')
                    if (i > 0) it.substring(0, i).lowercase() to it.substring(i + 1) else null
                }.toMap()
                if (pluginRaw.contains("v2ray-plugin", ignoreCase = true)) {
                    if (pluginKv["mode"].equals("websocket", ignoreCase = true) || pluginKv["mode"].isNullOrBlank()) {
                        network = "ws"
                    }
                    if (pluginParts.any { it.equals("tls", ignoreCase = true) }) {
                        security = "tls"
                    }
                    if (host.isBlank()) host = pluginKv["host"].orEmpty()
                    if (path.isBlank()) path = pluginKv["path"].orEmpty()
                } else if (pluginRaw.contains("obfs", ignoreCase = true)) {
                    if (pluginKv["obfs"].equals("http", ignoreCase = true)) {
                        network = "tcp"
                        headerType = "http"
                        if (host.isBlank()) host = pluginKv["obfs-host"].orEmpty()
                    }
                }
            }

            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)
            val is2022 = method.startsWith("2022-", ignoreCase = true)
            val summary = buildString {
                append(if (is2022) "SS-2022" else "SS")
                if (network != "tcp" || security != "none") {
                    append(" · ")
                    append(buildSecuritySummary(network, security, headerType))
                }
            }

            ServerConfig(
                id = stableServerId(subscriptionId, "ss", address, port, password, network, method, host, path, ""),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.SHADOWSOCKS,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = summary,
                uuid = password,
                network = network,
                headerType = headerType,
                host = host,
                path = path,
                security = security,
                sni = sni.ifBlank { host },
                allowInsecure = isTruthFlag(params["allowInsecure"]) || isTruthFlag(params["insecure"]),
                shadowsocksMethod = method
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses Hysteria2 URIs: hy2://auth@host:port/?sni=...&insecure=1&obfs=salamander&obfs-password=...#remark
     */
    private fun parseHysteria2(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val schemeEnd = rawUri.indexOf("://")
            if (schemeEnd <= 0) return null
            val withoutScheme = rawUri.substring(schemeEnd + 3)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""

            val queryIdx = beforeHash.indexOf('?')
            val authorityRaw = (if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash).removeSuffix("/")
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""

            val atIdx = authorityRaw.lastIndexOf('@')
            if (atIdx <= 0) return null
            val auth = safeUrlDecode(authorityRaw.substring(0, atIdx)).trim()
            val hostPortRaw = authorityRaw.substring(atIdx + 1).trim().removeSuffix("/")
            val (address, port) = parseHostPortWithDefault(hostPortRaw, defaultPort = 443) ?: return null

            val params = parseQueryParams(queryStr)
            val sni = params["sni"] ?: params["peer"] ?: address
            val alpn = params["alpn"].orEmpty().ifBlank { "h3" }
            val allowInsecure = isTruthFlag(params["insecure"]) || isTruthFlag(params["allowInsecure"])
            val obfsType = (params["obfs"] ?: "").trim().lowercase()
            val obfsPassword = params["obfs-password"] ?: params["obfs_password"] ?: ""
            val pinSha256 = params["pinSHA256"] ?: params["pinsha256"] ?: ""
            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            val summary = if (obfsType == "salamander" && obfsPassword.isNotBlank()) {
                "QUIC · Salamander"
            } else {
                "QUIC · TLS"
            }

            ServerConfig(
                id = stableServerId(subscriptionId, "hy2", address, port, auth, sni, obfsType, obfsPassword, "", ""),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.HYSTERIA2,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = summary,
                uuid = auth,
                network = "hysteria",
                security = "tls",
                sni = sni,
                alpn = alpn,
                allowInsecure = allowInsecure,
                hysteriaObfsType = obfsType,
                hysteriaObfsPassword = obfsPassword,
                hysteriaPinSha256 = pinSha256
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses WireGuard URIs: wireguard://privateKey@host:port?publickey=...&address=...&reserved=...&mtu=...#remark
     */
    private fun parseWireGuard(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val schemeEnd = rawUri.indexOf("://")
            if (schemeEnd <= 0) return null
            val withoutScheme = rawUri.substring(schemeEnd + 3)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""

            val queryIdx = beforeHash.indexOf('?')
            val authority = (if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash).removeSuffix("/")
            val queryStr = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else ""

            val atIdx = authority.lastIndexOf('@')
            if (atIdx <= 0) return null
            val privateKey = safeUrlDecode(authority.substring(0, atIdx)).trim()
            val (address, port) = parseHostPort(authority.substring(atIdx + 1)) ?: return null

            val paramsLower = parseQueryParams(queryStr).entries.associate { it.key.lowercase() to it.value }
            val publicKey = paramsLower["publickey"] ?: paramsLower["public_key"] ?: paramsLower["peerpublickey"] ?: ""
            if (privateKey.isBlank() || publicKey.isBlank()) return null

            val psk = paramsLower["presharedkey"] ?: paramsLower["pre_shared_key"] ?: paramsLower["psk"] ?: ""
            val localAddr = (paramsLower["address"] ?: paramsLower["localaddress"] ?: paramsLower["ip"] ?: "")
                .ifBlank { "172.16.0.2/32" }
            val reserved = paramsLower["reserved"].orEmpty()
            val mtu = paramsLower["mtu"]?.toIntOrNull()?.coerceIn(1200, 1500) ?: 1420
            val keepAlive = (paramsLower["keepalive"] ?: paramsLower["persistentkeepalive"])?.toIntOrNull()?.coerceIn(0, 120) ?: 25
            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            ServerConfig(
                id = stableServerId(subscriptionId, "wg", address, port, publicKey, localAddr, reserved, "", "", ""),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.WIREGUARD,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = "UDP · Noise",
                uuid = privateKey,
                network = "udp",
                wireGuardPublicKey = publicKey,
                wireGuardPreSharedKey = psk,
                wireGuardLocalAddress = localAddr,
                wireGuardReserved = reserved,
                wireGuardMtu = mtu,
                wireGuardKeepAlive = keepAlive
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses standard WireGuard INI (.conf) text pasted directly by the user.
     */
    private fun parseWireGuardIni(iniText: String, subscriptionId: String): ServerConfig? {
        return try {
            var section = ""
            var privateKey = ""
            var localAddress = ""
            var mtu = 1420
            var publicKey = ""
            var psk = ""
            var endpoint = ""
            var keepAlive = 25
            var reserved = ""

            iniText.lineSequence().forEach { rawLine ->
                val line = rawLine.substringBefore('#').trim()
                if (line.isEmpty()) return@forEach
                if (line.startsWith("[") && line.endsWith("]")) {
                    section = line.substring(1, line.length - 1).trim().lowercase()
                    return@forEach
                }
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                val k = line.substring(0, eq).trim().lowercase()
                val v = line.substring(eq + 1).trim()
                when (section) {
                    "interface" -> when (k) {
                        "privatekey" -> privateKey = v
                        "address" -> localAddress = if (localAddress.isBlank()) v else "$localAddress,$v"
                        "mtu" -> mtu = v.toIntOrNull()?.coerceIn(1200, 1500) ?: 1420
                        "reserved" -> reserved = v
                    }
                    "peer" -> when (k) {
                        "publickey" -> publicKey = v
                        "presharedkey" -> psk = v
                        "endpoint" -> endpoint = v
                        "persistentkeepalive" -> keepAlive = v.toIntOrNull()?.coerceIn(0, 120) ?: 25
                        "reserved" -> if (reserved.isBlank()) reserved = v
                    }
                }
            }

            if (privateKey.isBlank() || publicKey.isBlank() || endpoint.isBlank()) return null
            val (address, port) = parseHostPort(endpoint) ?: return null
            val country = CountryDetector.detect("WireGuard $address", address)

            ServerConfig(
                id = stableServerId(subscriptionId, "wg_ini", address, port, publicKey, localAddress, reserved, "", "", ""),
                subscriptionId = subscriptionId,
                name = "WireGuard ($address)",
                protocol = ProtocolType.WIREGUARD,
                address = address,
                port = port,
                rawUri = iniText,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = "UDP · Noise",
                uuid = privateKey,
                network = "udp",
                wireGuardPublicKey = publicKey,
                wireGuardPreSharedKey = psk,
                wireGuardLocalAddress = localAddress.ifBlank { "172.16.0.2/32" },
                wireGuardReserved = reserved,
                wireGuardMtu = mtu,
                wireGuardKeepAlive = keepAlive
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses SOCKS5 URIs: socks://user:pass@host:port#remark, socks://base64(user:pass)@host:port#remark, socks5://host:port#remark
     */
    private fun parseSocks(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val schemeEnd = rawUri.indexOf("://")
            if (schemeEnd <= 0) return null
            val withoutScheme = rawUri.substring(schemeEnd + 3)
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""
            val beforeQuery = beforeHash.substringBefore('?').removeSuffix("/")

            var username = ""
            var password = ""
            val address: String
            val port: Int

            val atIdx = beforeQuery.lastIndexOf('@')
            if (atIdx > 0) {
                val userPartRaw = beforeQuery.substring(0, atIdx)
                val decodedUser = if (userPartRaw.contains(':')) {
                    safeUrlDecode(userPartRaw)
                } else {
                    decodeBase64Flexible(userPartRaw) ?: safeUrlDecode(userPartRaw)
                }
                val colon = decodedUser.indexOf(':')
                if (colon >= 0) {
                    username = decodedUser.substring(0, colon)
                    password = decodedUser.substring(colon + 1)
                } else {
                    username = decodedUser
                }
                val hp = parseHostPort(beforeQuery.substring(atIdx + 1)) ?: return null
                address = hp.first
                port = hp.second
            } else {
                val directHp = parseHostPort(beforeQuery)
                if (directHp != null) {
                    address = directHp.first
                    port = directHp.second
                } else {
                    val decodedFull = decodeBase64Flexible(beforeQuery) ?: return null
                    val at2 = decodedFull.lastIndexOf('@')
                    if (at2 > 0) {
                        val userPart = decodedFull.substring(0, at2)
                        val colon = userPart.indexOf(':')
                        if (colon >= 0) {
                            username = userPart.substring(0, colon)
                            password = userPart.substring(colon + 1)
                        }
                        val hp = parseHostPort(decodedFull.substring(at2 + 1)) ?: return null
                        address = hp.first
                        port = hp.second
                    } else {
                        val hp = parseHostPort(decodedFull) ?: return null
                        address = hp.first
                        port = hp.second
                    }
                }
            }

            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            ServerConfig(
                id = stableServerId(subscriptionId, "socks", address, port, username, password, "", "", "", ""),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.SOCKS,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = "SOCKS5",
                uuid = password,
                username = username
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun tryParseHttpProxyIfExplicit(rawUri: String, subscriptionId: String): ServerConfig? {
        val lower = rawUri.lowercase()
        if (lower.startsWith("http-proxy://") || lower.startsWith("https-proxy://")) {
            return parseHttpProxy(rawUri, subscriptionId)
        }
        // Only treat http(s):// as HTTP proxy if it has explicit user:pass@host:port and NO path (so subscription URLs never collide!)
        if ((lower.startsWith("http://") || lower.startsWith("https://")) && rawUri.contains("@")) {
            val withoutScheme = rawUri.substringAfter("://").substringBefore('#').substringBefore('?')
            if (!withoutScheme.contains('/')) {
                return parseHttpProxy(rawUri, subscriptionId)
            }
        }
        return null
    }

    private fun parseHttpProxy(rawUri: String, subscriptionId: String): ServerConfig? {
        return try {
            val lower = rawUri.lowercase()
            val isTls = lower.startsWith("https-proxy://") || lower.startsWith("https://")
            val withoutScheme = rawUri.substringAfter("://")
            val hashIdx = withoutScheme.indexOf('#')
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val remarkRaw = if (hashIdx >= 0) withoutScheme.substring(hashIdx + 1) else ""
            val authority = beforeHash.substringBefore('?').removeSuffix("/")

            var username = ""
            var password = ""
            val hostPortStr: String
            val atIdx = authority.lastIndexOf('@')
            if (atIdx > 0) {
                val userPart = safeUrlDecode(authority.substring(0, atIdx))
                val colon = userPart.indexOf(':')
                if (colon >= 0) {
                    username = userPart.substring(0, colon)
                    password = userPart.substring(colon + 1)
                } else {
                    username = userPart
                }
                hostPortStr = authority.substring(atIdx + 1)
            } else {
                hostPortStr = authority
            }

            val (address, port) = parseHostPortWithDefault(hostPortStr, if (isTls) 443 else 8080) ?: return null
            val remark = safeUrlDecode(remarkRaw).trim().ifBlank { "$address:$port" }
            val country = CountryDetector.detect(remark, address)

            ServerConfig(
                id = stableServerId(subscriptionId, "http", address, port, username, password, isTls, "", "", ""),
                subscriptionId = subscriptionId,
                name = remark,
                protocol = ProtocolType.HTTP,
                address = address,
                port = port,
                rawUri = rawUri,
                countryCode = country.code,
                countryNameFa = country.nameFa,
                flagEmoji = country.flag,
                securitySummary = if (isTls) "HTTPS" else "HTTP",
                uuid = password,
                username = username,
                security = if (isTls) "tls" else "none",
                sni = if (isTls) address else ""
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses raw Xray JSON configurations (single full config, single outbound object, or JSON array of configs).
     * Enables full native support for any Xray outbound including MASQUE, Finalmask, XHTTP extra, Reality ML-DSA-65, etc.
     */
    private fun parseXrayJsonConfigs(jsonText: String, subscriptionId: String): List<ServerConfig> {
        return try {
            val root = JsonParser.parseString(jsonText)
            val configs = mutableListOf<ServerConfig>()
            if (root.isJsonArray) {
                root.asJsonArray.forEachIndexed { idx, el ->
                    if (el.isJsonObject) {
                        extractServerFromXrayJsonObject(el.asJsonObject, subscriptionId, idx + 1)?.let { configs.add(it) }
                    }
                }
            } else if (root.isJsonObject) {
                extractServerFromXrayJsonObject(root.asJsonObject, subscriptionId, 1)?.let { configs.add(it) }
            }
            configs
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractServerFromXrayJsonObject(
        obj: JsonObject,
        subscriptionId: String,
        index: Int
    ): ServerConfig? {
        val ignoredProtocols = setOf("freedom", "blackhole", "dns", "loopback")
        val targetOutbound: JsonObject = when {
            obj.has("outbounds") && obj.get("outbounds").isJsonArray -> {
                val arr = obj.getAsJsonArray("outbounds")
                arr.firstOrNull {
                    it.isJsonObject && it.asJsonObject.str("protocol").lowercase() !in ignoredProtocols
                }?.asJsonObject ?: return null
            }
            obj.has("protocol") && obj.str("protocol").lowercase() !in ignoredProtocols -> obj
            else -> return null
        }

        val protoStr = targetOutbound.str("protocol").lowercase()
        if (protoStr.isBlank()) return null

        val remarks = obj.str("remarks")
            .ifBlank { obj.str("ps") }
            .ifBlank { obj.str("name") }
            .ifBlank { targetOutbound.str("tag").takeUnless { it.equals("proxy", ignoreCase = true) }.orEmpty() }

        val (address, port) = extractAddressPortFromOutbound(targetOutbound)
        val displayName = remarks.ifBlank {
            if (address.isNotBlank()) "${protoStr.uppercase()} · $address" else "Xray JSON #$index"
        }
        val country = CountryDetector.detect(displayName, address)
        val rawOutbound = targetOutbound.toString()

        return ServerConfig(
            id = stableServerId(subscriptionId, "json", protoStr, address, port, rawOutbound.hashCode(), index),
            subscriptionId = subscriptionId,
            name = displayName,
            protocol = ProtocolType.CUSTOM_JSON,
            address = address.ifBlank { "xray-json" },
            port = if (port in 1..65535) port else 443,
            rawUri = rawOutbound,
            countryCode = country.code,
            countryNameFa = country.nameFa,
            flagEmoji = country.flag,
            securitySummary = protoStr.uppercase(),
            rawOutboundJson = rawOutbound
        )
    }

    private fun extractAddressPortFromOutbound(outbound: JsonObject): Pair<String, Int> {
        val settings = outbound.getAsJsonObject("settings") ?: return "" to 443
        // vless / vmess -> vnext[0]
        settings.getAsJsonArray("vnext")?.firstOrNull()?.asJsonObject?.let { v ->
            val a = v.str("address")
            val p = v.intVal("port", 443)
            if (a.isNotBlank()) return a to p
        }
        // trojan / shadowsocks / socks / http -> servers[0]
        settings.getAsJsonArray("servers")?.firstOrNull()?.asJsonObject?.let { s ->
            val a = s.str("address")
            val p = s.intVal("port", 443)
            if (a.isNotBlank()) return a to p
        }
        // hysteria / direct -> settings.address + settings.port
        val directAddr = settings.str("address")
        if (directAddr.isNotBlank()) {
            return directAddr to settings.intVal("port", 443)
        }
        // wireguard -> peers[0].endpoint
        settings.getAsJsonArray("peers")?.firstOrNull()?.asJsonObject?.let { p ->
            val ep = p.str("endpoint")
            parseHostPort(ep)?.let { return it }
        }
        return "" to 443
    }

    private fun buildSecuritySummary(network: String, security: String, headerType: String): String {
        val parts = mutableListOf<String>()
        when (network.lowercase()) {
            "ws" -> parts.add("WS")
            "grpc" -> parts.add("gRPC")
            "httpupgrade" -> parts.add("HTTPUp")
            "xhttp", "splithttp" -> parts.add("XHTTP")
            "h2", "http" -> parts.add("H2")
            "kcp", "mkcp" -> parts.add("mKCP")
            "hysteria" -> parts.add("QUIC")
            else -> if (headerType == "http") parts.add("TCP+HTTP") else parts.add("TCP")
        }
        when (security.lowercase()) {
            "reality" -> parts.add("REALITY")
            "tls" -> parts.add("TLS")
        }
        return parts.joinToString(" · ")
    }

    internal fun parseHostPort(hostPort: String): Pair<String, Int>? {
        val trimmed = hostPort.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("[")) {
            val endBracket = trimmed.indexOf(']')
            if (endBracket <= 1) return null
            val host = trimmed.substring(1, endBracket)
            val portPart = trimmed.substring(endBracket + 1).removePrefix(":")
            val port = portPart.toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            host to port
        } else {
            val lastColon = trimmed.lastIndexOf(':')
            if (lastColon <= 0) return null
            val host = trimmed.substring(0, lastColon)
            val port = trimmed.substring(lastColon + 1).toIntOrNull() ?: return null
            if (host.isBlank() || port !in 1..65535) return null
            host to port
        }
    }

    private fun parseHostPortWithDefault(hostPort: String, defaultPort: Int): Pair<String, Int>? {
        parseHostPort(hostPort)?.let { return it }
        val trimmed = hostPort.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return null
        // Support Hysteria2 port-hopping syntax host:443,10000-20000 or host-only without port
        val base = trimmed.substringBefore(',')
        parseHostPort(base)?.let { return it }
        val cleanHost = base.removePrefix("[").removeSuffix("]")
        return if (cleanHost.isNotBlank() && !cleanHost.contains(' ')) cleanHost to defaultPort else null
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        query.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = safeUrlDecode(pair.substring(0, idx)).trim()
                val v = safeUrlDecode(pair.substring(idx + 1)).trim()
                result[k] = v
            }
        }
        return result
    }

    private fun safeUrlDecode(value: String): String {
        return try {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            value
        }
    }

    fun decodeBase64Flexible(input: String): String? {
        val cleaned = input.replace(Regex("\\s+"), "")
        if (cleaned.isEmpty()) return null
        val standard = cleaned.replace('-', '+').replace('_', '/')
        val padLen = (4 - (standard.length % 4)) % 4
        val padded = standard + "=".repeat(padLen)
        return try {
            String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun detectStaticIpHint(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("static") ||
            lower.contains("fixed") ||
            lower.contains("ثابت") ||
            lower.contains("تک کاربر") ||
            lower.contains("اختصاصی") ||
            lower.contains("trade") ||
            lower.contains("ترید")
    }

    private fun stableServerId(vararg parts: Any): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val raw = parts.joinToString("|")
        val bytes = digest.digest(raw.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject.str(key: String): String {
        val el: JsonElement = this.get(key) ?: return ""
        return if (el.isJsonNull) "" else el.asString
    }

    private fun JsonObject.intVal(key: String, default: Int = 0): Int {
        val el: JsonElement = this.get(key) ?: return default
        if (el.isJsonNull) return default
        return try {
            el.asInt
        } catch (_: Exception) {
            el.asString.trim().toIntOrNull() ?: default
        }
    }

    const val STANDALONE_SUB_ID = "__manual_configs__"
}
