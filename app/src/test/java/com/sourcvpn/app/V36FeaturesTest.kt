package com.sourcvpn.app

import com.google.gson.JsonParser
import com.sourcvpn.app.core.SpeedTestEngine
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.ui.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V36FeaturesTest {

    private fun sampleServer(): ServerConfig = ServerConfig(
        id = "srv-1",
        subscriptionId = "sub-1",
        name = "Germany Test",
        protocol = ProtocolType.VLESS,
        address = "example.com",
        port = 443,
        rawUri = "vless://11111111-1111-1111-1111-111111111111@example.com:443?type=ws&security=tls#Germany",
        uuid = "11111111-1111-1111-1111-111111111111",
        network = "ws",
        security = "tls",
        sni = "example.com",
        path = "/"
    )

    @Test
    fun `xray binds local loopback by default when LAN sharing is off`() {
        val settings = AppSettings(lanProxyShareEnabled = false)
        val jsonStr = XrayConfigBuilder.buildVpnConfig(sampleServer(), settings)
        val root = JsonParser.parseString(jsonStr).asJsonObject
        val inbounds = root.getAsJsonArray("inbounds")
        assertEquals(2, inbounds.size())
        for (i in 0 until inbounds.size()) {
            assertEquals("127.0.0.1", inbounds[i].asJsonObject.get("listen").asString)
        }
    }

    @Test
    fun `xray binds 0_0_0_0 on socks and http when LAN sharing is enabled`() {
        val settings = AppSettings(lanProxyShareEnabled = true)
        val jsonStr = XrayConfigBuilder.buildVpnConfig(sampleServer(), settings)
        val root = JsonParser.parseString(jsonStr).asJsonObject
        val inbounds = root.getAsJsonArray("inbounds")
        assertEquals(2, inbounds.size())
        for (i in 0 until inbounds.size()) {
            assertEquals("0.0.0.0", inbounds[i].asJsonObject.get("listen").asString)
        }
    }

    @Test
    fun `speed test quality evaluation covers all tiers`() {
        assertEquals("EXCELLENT", SpeedTestEngine.evaluateQualityRating(42.0, 120, 18))
        assertEquals("GOOD", SpeedTestEngine.evaluateQualityRating(15.0, 290, 40))
        assertEquals("FAIR", SpeedTestEngine.evaluateQualityRating(5.5, 480, 90))
        assertEquals("WEAK", SpeedTestEngine.evaluateQualityRating(1.2, 800, 150))
    }

    @Test
    fun `app strings cover Persian English and Russian completely`() {
        AppLanguage.entries.forEach { lang ->
            val s = AppStrings.forLanguage(lang)
            assertEquals(lang, s.language)
            assertTrue(s.navHome.isNotBlank())
            assertTrue(s.navSubscriptions.isNotBlank())
            assertTrue(s.navSettings.isNotBlank())
            assertTrue(s.lanScreenTitle.isNotBlank())
            assertTrue(s.lanGuideHotspotSteps.isNotEmpty())
            assertTrue(s.lanGuideAndroidSteps.isNotEmpty())
            assertTrue(s.lanGuideIphoneSteps.isNotEmpty())
            assertTrue(s.lanGuideConsoleSteps.isNotEmpty())
            assertTrue(s.lanGuideTvSteps.isNotEmpty())
            assertTrue(s.menuSubQrCode.isNotBlank())
        }
        assertFalse(AppStrings.forLanguage(AppLanguage.EN).navHome == AppStrings.forLanguage(AppLanguage.RU).navHome)
    }
}
