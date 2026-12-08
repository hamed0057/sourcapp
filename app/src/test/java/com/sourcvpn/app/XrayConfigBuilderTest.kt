package com.sourcvpn.app

import com.google.gson.JsonParser
import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.DirectBypassCatalog
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderTest {

    private val sampleServer = ServerConfig(
        id = "srv1",
        subscriptionId = "sub1",
        name = "Test DE",
        protocol = ProtocolType.VLESS,
        address = "de.example.com",
        port = 443,
        uuid = "11111111-1111-1111-1111-111111111111",
        security = "tls",
        sni = "de.example.com",
        rawUri = "vless://11111111-1111-1111-1111-111111111111@de.example.com:443?security=tls#Test"
    )

    @Test
    fun `http inbound and forced ir hosts route to proxy before iran direct bypass`() {
        val settings = AppSettings(bypassIranDomains = true, bypassLan = true)
        val json = XrayConfigBuilder.buildVpnConfig(
            server = sampleServer,
            settings = settings,
            forceProxyHosts = listOf("panel.example.ir", "203.0.113.10")
        )

        val root = JsonParser.parseString(json).asJsonObject
        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")

        var httpProxyIdx = -1
        var forcedDomainIdx = -1
        var forcedIpIdx = -1
        var iranDirectIdx = -1

        for (i in 0 until rules.size()) {
            val r = rules[i].asJsonObject
            val outbound = r.get("outboundTag").asString
            val inboundTags = r.getAsJsonArray("inboundTag")?.map { it.asString }.orEmpty()
            val domains = r.getAsJsonArray("domain")?.map { it.asString }.orEmpty()
            val ips = r.getAsJsonArray("ip")?.map { it.asString }.orEmpty()

            if (outbound == "proxy" && "http" in inboundTags) httpProxyIdx = i
            if (outbound == "proxy" && "full:panel.example.ir" in domains) forcedDomainIdx = i
            if (outbound == "proxy" && "203.0.113.10" in ips) forcedIpIdx = i
            if (outbound == "direct" && "domain:ir" in domains) iranDirectIdx = i
        }

        assertTrue("Expected http inbound proxy rule", httpProxyIdx >= 0)
        assertTrue("Expected forced domain proxy rule", forcedDomainIdx >= 0)
        assertTrue("Expected forced IP proxy rule", forcedIpIdx >= 0)
        assertTrue("Expected Iran direct bypass rule", iranDirectIdx >= 0)
        assertTrue("http inbound rule must precede Iran direct rule", httpProxyIdx < iranDirectIdx)
        assertTrue("forced .ir domain rule must precede Iran direct rule", forcedDomainIdx < iranDirectIdx)
        assertTrue("forced IP rule must precede Iran direct rule", forcedIpIdx < iranDirectIdx)
    }

    @Test
    fun `custom direct domains and unchecked preset domains route accurately`() {
        val settings = AppSettings(
            bypassIranDomains = true,
            disabledDirectPresetIds = setOf("snapp", "digikala"),
            customDirectDomains = listOf("mybank.example.com", "https://www.CustomPortal.ir/login")
        )
        val json = XrayConfigBuilder.buildVpnConfig(sampleServer, settings)
        val rules = JsonParser.parseString(json).asJsonObject
            .getAsJsonObject("routing").getAsJsonArray("rules")

        var uncheckedSnappProxyIdx = -1
        var directIdx = -1
        var directDomains = emptyList<String>()

        for (i in 0 until rules.size()) {
            val r = rules[i].asJsonObject
            val outbound = r.get("outboundTag").asString
            val domains = r.getAsJsonArray("domain")?.map { it.asString }.orEmpty()
            if (outbound == "proxy" && "domain:snapp.ir" in domains) uncheckedSnappProxyIdx = i
            if (outbound == "direct" && domains.isNotEmpty()) {
                directIdx = i
                directDomains = domains
            }
        }

        assertTrue("Unchecked snapp.ir must be forced to proxy before domain:ir", uncheckedSnappProxyIdx in 0 until directIdx)
        assertFalse("Unchecked digikala.com must not be in direct list", "domain:digikala.com" in directDomains)
        assertTrue("Custom domain must be in direct list", "domain:mybank.example.com" in directDomains)
        assertTrue("Normalized custom .ir domain must be in direct list", "domain:customportal.ir" in directDomains)
    }

    @Test
    fun `domain normalizer cleans urls and rejects invalid entries`() {
        assertEquals("example.com", DirectBypassCatalog.normalizeDomainInput("https://www.Example.COM/path?x=1"))
        assertEquals("bank.ir", DirectBypassCatalog.normalizeDomainInput("http://bank.ir:443/pay"))
        assertEquals("ir", DirectBypassCatalog.normalizeDomainInput("ir"))
        assertNull(DirectBypassCatalog.normalizeDomainInput("not a domain"))
        assertNull(DirectBypassCatalog.normalizeDomainInput("singleword"))
    }
}
