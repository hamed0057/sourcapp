package com.sourcvpn.app

import com.google.gson.JsonParser
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.core.SpeedTestEngine
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.LanShareRuntimeStats
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.ui.i18n.AppStrings
import com.sourcvpn.app.util.CountryDetector
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.MeteredProxyRelay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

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
    fun `xray binds standard loopback ports when LAN sharing is off`() {
        val settings = AppSettings(lanProxyShareEnabled = false)
        val jsonStr = XrayConfigBuilder.buildVpnConfig(sampleServer(), settings)
        val root = JsonParser.parseString(jsonStr).asJsonObject
        val inbounds = root.getAsJsonArray("inbounds")
        assertEquals(2, inbounds.size())
        assertEquals("127.0.0.1", inbounds[0].asJsonObject.get("listen").asString)
        assertEquals(XrayConfigBuilder.LOCAL_SOCKS_PORT, inbounds[0].asJsonObject.get("port").asInt)
        assertEquals("127.0.0.1", inbounds[1].asJsonObject.get("listen").asString)
        assertEquals(XrayConfigBuilder.LOCAL_HTTP_PORT, inbounds[1].asJsonObject.get("port").asInt)
    }

    @Test
    fun `xray binds internal loopback ports for metered LAN relay when LAN sharing is enabled`() {
        val settings = AppSettings(lanProxyShareEnabled = true)
        val jsonStr = XrayConfigBuilder.buildVpnConfig(sampleServer(), settings)
        val root = JsonParser.parseString(jsonStr).asJsonObject
        val inbounds = root.getAsJsonArray("inbounds")
        assertEquals(2, inbounds.size())
        assertEquals("127.0.0.1", inbounds[0].asJsonObject.get("listen").asString)
        assertEquals(XrayConfigBuilder.INTERNAL_SOCKS_PORT, inbounds[0].asJsonObject.get("port").asInt)
        assertEquals("127.0.0.1", inbounds[1].asJsonObject.get("listen").asString)
        assertEquals(XrayConfigBuilder.INTERNAL_HTTP_PORT, inbounds[1].asJsonObject.get("port").asInt)
    }

    @Test
    fun `metered LAN relay forwards data and counts exact upload and download bytes`() {
        val latestStats = AtomicReference(LanShareRuntimeStats())
        val echoServer = ServerSocket(0)
        val echoThread = Thread {
            try {
                val sock = echoServer.accept()
                sock.use { s ->
                    val buf = ByteArray(1024)
                    val n = s.getInputStream().read(buf)
                    if (n > 0) {
                        val reply = ByteArray(256) { 0x42 }
                        s.getOutputStream().write(reply)
                        s.getOutputStream().flush()
                    }
                }
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true; start() }

        val relay = MeteredProxyRelay(onStatsUpdate = { latestStats.set(it) })
        try {
            val started = relay.start(
                listenHttpPort = 0,
                targetHttpPort = echoServer.localPort,
                listenSocksPort = 0,
                targetSocksPort = echoServer.localPort,
                meterLoopbackForTest = true
            )
            assertTrue(started)
            assertTrue(relay.boundHttpPort > 0)

            Socket().use { client ->
                client.connect(InetSocketAddress("127.0.0.1", relay.boundHttpPort), 3000)
                val payload = ByteArray(128) { 0x41 }
                client.getOutputStream().write(payload)
                client.getOutputStream().flush()
                client.shutdownOutput()

                val received = client.getInputStream().readBytes()
                assertEquals(256, received.size)
            }

            // Wait deterministically for the 1-second stats ticker to publish the counted bytes
            val deadline = System.currentTimeMillis() + 4000L
            while (System.currentTimeMillis() < deadline) {
                val cur = latestStats.get()
                if (cur.totalUploadBytes >= 128L && cur.totalDownloadBytes >= 256L) break
                Thread.sleep(50)
            }
            val snap = latestStats.get()
            assertTrue(snap.isRelayRunning)
            assertEquals(1, snap.clients.size)
            assertEquals("127.0.0.1", snap.clients[0].ip)
            assertEquals("HTTP", snap.clients[0].protocolLabel)
            assertEquals(128L, snap.totalUploadBytes)
            assertEquals(256L, snap.totalDownloadBytes)

            relay.resetStats()
            val afterReset = latestStats.get()
            assertEquals(0L, afterReset.totalDownloadBytes)
            assertEquals(0L, afterReset.totalUploadBytes)
        } finally {
            relay.stop()
            try {
                echoServer.close()
            } catch (_: Throwable) {
            }
            echoThread.join(500)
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
    fun `3-language formatters have zero Persian leaks in English and Russian`() {
        val persianRegex = Regex("[\u0600-\u06FF\u06F0-\u06F9]")

        listOf(AppLanguage.EN, AppLanguage.RU).forEach { lang ->
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatDuration(404_000L, lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatDataSizeShort(783_200L, lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatDateNumeric(1_796_700_000_000L, lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatRelativeLastUpdated(System.currentTimeMillis() - 3600_000L, language = lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatRemainingVolumeSentence(1_000_000_000L, 1_000_000_000L, 20_000_000_000L, lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatRemainingVolumeSentence(0L, 1_000_000_000L, 0L, lang)))
            assertFalse(persianRegex.containsMatchIn(JalaliCalendar.formatRemainingDays(0L, language = lang)))
            assertFalse(persianRegex.containsMatchIn(CountryDetector.localizedName("CH", "سوئیس", lang)))
            assertFalse(persianRegex.containsMatchIn(ExitLocationResolver.formatLocalizedExitLocation("CH", "Geneva", "🇨🇭 سوئیس · ژنو", lang).orEmpty()))

            val s = AppStrings.forLanguage(lang)
            assertFalse(persianRegex.containsMatchIn(s.localizeSubscriptionName("اشتراک من", isStandalone = false, isCustomName = false)))
            assertFalse(persianRegex.containsMatchIn(s.localizeSubscriptionName("اشتراک ۲", isStandalone = false, isCustomName = false)))
            assertFalse(persianRegex.containsMatchIn(s.localizeSubscriptionName("کانفیگ‌های تکی", isStandalone = true, isCustomName = false)))
        }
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
            assertTrue(s.lanClientsTitle.isNotBlank())
            assertTrue(s.emptyFavoritesTitle.isNotBlank())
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
