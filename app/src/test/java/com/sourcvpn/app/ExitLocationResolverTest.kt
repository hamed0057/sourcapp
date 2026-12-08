package com.sourcvpn.app

import com.sourcvpn.app.core.ExitLocationResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExitLocationResolverTest {

    @Test
    fun buildLocationInfo_formatsCountryAndCityInPersianWithoutIp() {
        val loc = ExitLocationResolver.buildLocationInfo("DE", "Frankfurt am Main")
        assertEquals("🇩🇪 آلمان · فرانکفورت", loc.displayFa)
        assertEquals("DE|frankfurt am main", loc.locationKey)

        val locNl = ExitLocationResolver.buildLocationInfo("NL", "Amsterdam")
        assertEquals("🇳🇱 هلند · آمستردام", locNl.displayFa)
        assertEquals("NL|amsterdam", locNl.locationKey)
    }

    @Test
    fun locationKey_detectsCityOrCountryChangesForStaticIpCriterion() {
        val frankfurt = ExitLocationResolver.buildLocationInfo("DE", "Frankfurt")
        val frankfurtUpper = ExitLocationResolver.buildLocationInfo("de", "  FRANKFURT  ")
        val nuremberg = ExitLocationResolver.buildLocationInfo("DE", "Nuremberg")
        val amsterdam = ExitLocationResolver.buildLocationInfo("NL", "Amsterdam")

        assertEquals(frankfurt.locationKey, frankfurtUpper.locationKey)
        assertNotEquals(frankfurt.locationKey, nuremberg.locationKey)
        assertNotEquals(frankfurt.locationKey, amsterdam.locationKey)
    }
}
