package com.sourcvpn.app

import com.sourcvpn.app.core.ConfigParser
import com.sourcvpn.app.core.ConfigSerializer
import com.sourcvpn.app.core.GitHubUpdateChecker
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.util.SubscriptionQuotaAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V34FeaturesTest {

    @Test
    fun `config serializer preserves edited fields on round-trip parse`() {
        val original = ConfigParser.parseSingleUri(
            "vless://11111111-2222-3333-4444-555555555555@old.example.ir:443?type=ws&security=tls&host=old.example.ir&path=/ws&sni=old.example.ir#OldName",
            "sub1"
        )!!
        val edited = original.copy(
            name = "آلمان ویژه",
            address = "new.example.ir",
            port = 8443,
            host = "cdn.example.ir",
            path = "/custom-ws",
            sni = "sni.example.ir"
        )
        val serialized = ConfigSerializer.serialize(edited)
        val reparsed = ConfigParser.parseSingleUri(serialized, "sub1")
        assertNotNull(reparsed)
        assertEquals("آلمان ویژه", reparsed!!.name)
        assertEquals("new.example.ir", reparsed.address)
        assertEquals(8443, reparsed.port)
        assertEquals("cdn.example.ir", reparsed.host)
        assertEquals("/custom-ws", reparsed.path)
        assertEquals("sni.example.ir", reparsed.sni)
    }

    @Test
    fun `quota and expiry popup triggers below 15 percent or 2 days and respects cycle dismissal`() {
        val now = 1_800_000_000_000L
        val healthySub = SubscriptionGroup(
            id = "sub_ok",
            name = "اشتراک سالم",
            totalBytes = 20L * 1024 * 1024 * 1024,
            downloadBytes = 5L * 1024 * 1024 * 1024,
            expireTimestampSeconds = (now / 1000L) + (10L * 86400L)
        )
        assertNull(SubscriptionQuotaAlert.findPendingAlert(listOf(healthySub), emptySet(), emptySet(), now))

        val lowSub = healthySub.copy(
            id = "sub_low",
            name = "اشتراک من",
            downloadBytes = 18L * 1024 * 1024 * 1024, // 10% left
            expireTimestampSeconds = (now / 1000L) + (36L * 3600L) // 1.5 days left
        )
        val alert = SubscriptionQuotaAlert.findPendingAlert(listOf(lowSub), emptySet(), emptySet(), now)
        assertNotNull(alert)
        assertEquals(2, alert!!.reasonsFa.size)

        // Remind later (session dismiss)
        assertNull(SubscriptionQuotaAlert.findPendingAlert(listOf(lowSub), emptySet(), setOf(lowSub.id), now))

        // Don't show again for this cycle
        val dismissedKeys = setOf(alert.cycleKey)
        assertNull(SubscriptionQuotaAlert.findPendingAlert(listOf(lowSub), dismissedKeys, emptySet(), now))

        // After subscription renewal with a new expiry timestamp, alert works again in the next cycle
        val renewedLow = lowSub.copy(expireTimestampSeconds = (now / 1000L) + (20L * 3600L))
        assertNotNull(SubscriptionQuotaAlert.findPendingAlert(listOf(renewedLow), dismissedKeys, emptySet(), now))
    }

    @Test
    fun `github semver comparator detects newer versions accurately`() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("v3.5.0", "3.4.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("3.4.1", "3.4.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("v4.0.0", "3.9.9"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v3.4.0", "3.4.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v3.3.9", "3.4.0"))
    }
}
