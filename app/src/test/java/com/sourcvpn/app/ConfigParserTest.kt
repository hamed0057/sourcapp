package com.sourcvpn.app

import com.google.gson.JsonParser
import com.sourcvpn.app.core.ConfigParser
import com.sourcvpn.app.core.ImportPayload
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ProtocolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Base64

class ConfigParserTest {

    @Test
    fun parseVlessReality_parsesAllFieldsAndBuildsValidXrayJson() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@de1.example.com:443" +
            "?type=tcp&security=reality&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789&fp=chrome" +
            "&sni=www.google.com&sid=6ba85179e30d4fc2&spx=%2F&flow=xtls-rprx-vision#%F0%9F%87%A9%F0%9F%87%AA%20%D8%A2%D9%84%D9%85%D8%A7%D9%86%201"

        val cfg = ConfigParser.parseSingleUri(uri, "sub_1")
        assertNotNull(cfg)
        cfg!!
        assertEquals(ProtocolType.VLESS, cfg.protocol)
        assertEquals("de1.example.com", cfg.address)
        assertEquals(443, cfg.port)
        assertEquals("11111111-2222-3333-4444-555555555555", cfg.uuid)
        assertEquals("reality", cfg.security)
        assertEquals("xtls-rprx-vision", cfg.flow)
        assertEquals("www.google.com", cfg.sni)
        assertEquals("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789", cfg.realityPublicKey)
        assertEquals("6ba85179e30d4fc2", cfg.realityShortId)
        assertEquals("DE", cfg.countryCode)
        assertEquals("آلمان", cfg.countryNameFa)
        assertEquals("🇩🇪", cfg.flagEmoji)

        val xrayJson = XrayConfigBuilder.buildVpnConfig(cfg, AppSettings())
        val parsed = JsonParser.parseString(xrayJson).asJsonObject
        val proxyOutbound = parsed.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals("vless", proxyOutbound.get("protocol").asString)
        val realitySettings = proxyOutbound.getAsJsonObject("streamSettings").getAsJsonObject("realitySettings")
        assertEquals("www.google.com", realitySettings.get("serverName").asString)
        assertEquals("AbCdEfGhIjKlMnOpQrStUvWxYz0123456789", realitySettings.get("publicKey").asString)
        // Mux must remain disabled with xtls-rprx-vision
        assertFalse(proxyOutbound.getAsJsonObject("mux").get("enabled").asBoolean)
    }

    @Test
    fun parseVmessBase64Json_parsesWsTlsCorrectly() {
        val rawJson = """
            {"v":"2","ps":"🇳🇱 Netherlands WS","add":"nl.example.com","port":"443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example.com","path":"/ws-v2","tls":"tls","sni":"cdn.example.com","fp":"firefox"}
        """.trimIndent()
        val b64 = Base64.getEncoder().encodeToString(rawJson.toByteArray(StandardCharsets.UTF_8))
        val cfg = ConfigParser.parseSingleUri("vmess://$b64", "sub_1")
        assertNotNull(cfg)
        cfg!!
        assertEquals(ProtocolType.VMESS, cfg.protocol)
        assertEquals("nl.example.com", cfg.address)
        assertEquals(443, cfg.port)
        assertEquals("ws", cfg.network)
        assertEquals("tls", cfg.security)
        assertEquals("/ws-v2", cfg.path)
        assertEquals("cdn.example.com", cfg.host)
        assertEquals("NL", cfg.countryCode)
        assertEquals("هلند", cfg.countryNameFa)

        val xrayJson = XrayConfigBuilder.buildVpnConfig(cfg, AppSettings())
        val parsed = JsonParser.parseString(xrayJson).asJsonObject
        val proxyOutbound = parsed.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals("vmess", proxyOutbound.get("protocol").asString)
        val wsSettings = proxyOutbound.getAsJsonObject("streamSettings").getAsJsonObject("wsSettings")
        assertEquals("/ws-v2", wsSettings.get("path").asString)
    }

    @Test
    fun parse3xUiSubscriptionHeaders_extractsQuotaExpiryAndBase64Title() {
        val persianTitle = "اشتراک IP ثابت آلمان"
        val encodedTitle = "base64:" + Base64.getEncoder().encodeToString(persianTitle.toByteArray(StandardCharsets.UTF_8))
        val headers = mapOf(
            "Subscription-Userinfo" to "upload=2147483648; download=38654705664; total=53687091200; expire=1799000000",
            "Profile-Title" to encodedTitle,
            "Profile-Update-Interval" to "6",
            "Profile-Web-Page-Url" to "https://t.me/sourcvpn_bot?start=renew_abc123"
        )
        val parsed = ConfigParser.parseSubscriptionHeaders(headers)
        assertTrue(parsed.hasQuotaInfo)
        assertEquals(persianTitle, parsed.title)
        assertEquals(2147483648L, parsed.uploadBytes)
        assertEquals(38654705664L, parsed.downloadBytes)
        assertEquals(53687091200L, parsed.totalBytes)
        assertEquals(1799000000L, parsed.expireTimestampSeconds)
        assertEquals(6, parsed.updateIntervalHours)
        assertEquals("https://t.me/sourcvpn_bot?start=renew_abc123", parsed.renewUrl)
        assertTrue(parsed.isStaticIpHint)
    }

    @Test
    fun parseTelegramBotDeepLink_supportsSourcVpnAndV2BoxSchemes() {
        val deepLink = "sourcvpn://import?url=https%3A%2F%2Fsub.example.com%3A2096%2Fsub%2Fuser123&name=%D8%B3%D8%B1%D9%88%DB%8C%D8%B3+%D9%85%D9%86&static_ip=1"
        val payload = ConfigParser.parseImportInput(deepLink)
        assertTrue(payload is ImportPayload.SubscriptionLink)
        val sub = payload as ImportPayload.SubscriptionLink
        assertEquals("https://sub.example.com:2096/sub/user123", sub.url)
        assertTrue(sub.isStaticIp)

        val v2boxLink = "v2box://install-sub?url=https%3A%2F%2Fpanel.example.com%2Fsub%2Fxyz&name=VIP"
        val payload2 = ConfigParser.parseImportInput(v2boxLink)
        assertTrue(payload2 is ImportPayload.SubscriptionLink)
        assertEquals("https://panel.example.com/sub/xyz", (payload2 as ImportPayload.SubscriptionLink).url)
    }

    @Test
    fun parseHysteria2WithSalamander_buildsValidXrayFinalmaskJson() {
        val uri = "hy2://secret-auth@hy2.example.com:8443/?sni=cdn.example.com&insecure=1&obfs=salamander&obfs-password=obfs123&alpn=h3#%F0%9F%87%A8%F0%9F%87%AD%20Hysteria2%20CH"
        val cfg = ConfigParser.parseSingleUri(uri, "sub_hy2")
        assertNotNull(cfg)
        cfg!!
        assertEquals(ProtocolType.HYSTERIA2, cfg.protocol)
        assertEquals("hy2.example.com", cfg.address)
        assertEquals(8443, cfg.port)
        assertEquals("secret-auth", cfg.uuid)
        assertEquals("salamander", cfg.hysteriaObfsType)
        assertEquals("obfs123", cfg.hysteriaObfsPassword)
        assertTrue(cfg.allowInsecure)

        val xrayJson = XrayConfigBuilder.buildVpnConfig(cfg, AppSettings(enableFragment = true, enableMux = true))
        val root = JsonParser.parseString(xrayJson).asJsonObject
        val proxy = root.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals("hysteria", proxy.get("protocol").asString)
        assertEquals(2, proxy.getAsJsonObject("settings").get("version").asInt)
        val stream = proxy.getAsJsonObject("streamSettings")
        assertEquals("hysteria", stream.get("network").asString)
        assertEquals("secret-auth", stream.getAsJsonObject("hysteriaSettings").get("auth").asString)
        val udpMask = stream.getAsJsonObject("finalmask").getAsJsonArray("udp")[0].asJsonObject
        assertEquals("salamander", udpMask.get("type").asString)
        assertEquals("obfs123", udpMask.getAsJsonObject("settings").get("password").asString)
        // Fragment & mux must NOT be added to UDP Hysteria2
        assertFalse(proxy.has("mux"))
        assertFalse(stream.has("sockopt"))
    }

    @Test
    fun parseWireGuardUriAndIni_buildsValidXrayWireGuardJson() {
        val uri = "wireguard://PrivKey123=@wg.example.com:51820?publickey=PubKey456=&address=172.16.0.2/32&reserved=10,20,30&mtu=1280&presharedkey=Psk789=#DE%20WG"
        val cfg = ConfigParser.parseSingleUri(uri, "sub_wg")
        assertNotNull(cfg)
        cfg!!
        assertEquals(ProtocolType.WIREGUARD, cfg.protocol)
        assertEquals("wg.example.com", cfg.address)
        assertEquals(51820, cfg.port)
        assertEquals("PrivKey123=", cfg.uuid)
        assertEquals("PubKey456=", cfg.wireGuardPublicKey)
        assertEquals(1280, cfg.wireGuardMtu)

        val xrayJson = XrayConfigBuilder.buildVpnConfig(cfg, AppSettings(enableFragment = true, enableMux = true))
        val root = JsonParser.parseString(xrayJson).asJsonObject
        val proxy = root.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals("wireguard", proxy.get("protocol").asString)
        val settingsObj = proxy.getAsJsonObject("settings")
        assertEquals("PrivKey123=", settingsObj.get("secretKey").asString)
        assertTrue(settingsObj.get("noKernelTun").asBoolean)
        assertEquals(3, settingsObj.getAsJsonArray("reserved").size())
        assertEquals("wg.example.com:51820", settingsObj.getAsJsonArray("peers")[0].asJsonObject.get("endpoint").asString)
        assertFalse(proxy.has("mux"))

        val iniText = """
            [Interface]
            PrivateKey = IniPrivKey=
            Address = 10.7.0.2/32
            MTU = 1380

            [Peer]
            PublicKey = IniPubKey=
            Endpoint = 1.2.3.4:51820
            PersistentKeepalive = 20
        """.trimIndent()
        val iniPayload = ConfigParser.parseImportInput(iniText)
        assertTrue(iniPayload is ImportPayload.DirectConfigs)
        val iniCfg = (iniPayload as ImportPayload.DirectConfigs).configs.first()
        assertEquals(ProtocolType.WIREGUARD, iniCfg.protocol)
        assertEquals("1.2.3.4", iniCfg.address)
        assertEquals(51820, iniCfg.port)
        assertEquals("IniPubKey=", iniCfg.wireGuardPublicKey)
    }

    @Test
    fun parseSocksHttpAndCustomXrayJson_supportedCleanly() {
        val socksCfg = ConfigParser.parseSingleUri("socks5://alice:pass123@10.20.30.40:1080#MySocks")
        assertNotNull(socksCfg)
        assertEquals(ProtocolType.SOCKS, socksCfg!!.protocol)
        assertEquals("alice", socksCfg.username)
        assertEquals("pass123", socksCfg.uuid)

        val httpCfg = ConfigParser.parseSingleUri("https-proxy://bob:secret@proxy.example.com:8443#MyHTTPS")
        assertNotNull(httpCfg)
        assertEquals(ProtocolType.HTTP, httpCfg!!.protocol)
        assertEquals("tls", httpCfg.security)

        val customJson = """
            {
              "remarks": "Custom Masque NL",
              "outbounds": [
                {
                  "tag": "custom-out",
                  "protocol": "vless",
                  "settings": { "vnext": [ { "address": "nl2.example.com", "port": 443, "users": [ { "id": "11111111-1111-1111-1111-111111111111", "encryption": "none" } ] } ] }
                }
              ]
            }
        """.trimIndent()
        val jsonPayload = ConfigParser.parseImportInput(customJson)
        assertTrue(jsonPayload is ImportPayload.DirectConfigs)
        val jsonCfg = (jsonPayload as ImportPayload.DirectConfigs).configs.first()
        assertEquals(ProtocolType.CUSTOM_JSON, jsonCfg.protocol)
        assertEquals("Custom Masque NL", jsonCfg.name)
        val built = JsonParser.parseString(XrayConfigBuilder.buildVpnConfig(jsonCfg, AppSettings())).asJsonObject
        val out0 = built.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals("proxy", out0.get("tag").asString)
        assertEquals("vless", out0.get("protocol").asString)
    }

    @Test
    fun defaultAppSettings_staticIpIsOffByDefault() {
        val defaults = AppSettings()
        assertFalse(defaults.staticIpAutoReconnect)
    }
}
