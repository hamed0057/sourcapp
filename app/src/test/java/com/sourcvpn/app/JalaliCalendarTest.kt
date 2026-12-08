package com.sourcvpn.app

import com.sourcvpn.app.util.JalaliCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JalaliCalendarTest {

    @Test
    fun gregorianToJalali_nowruzAndKnownDatesAreAccurate() {
        // 2026-03-21 == 1405/01/01 (Nowruz 1405)
        val nowruz1405 = JalaliCalendar.gregorianToJalali(2026, 3, 21)
        assertEquals(1405, nowruz1405.year)
        assertEquals(1, nowruz1405.month)
        assertEquals(1, nowruz1405.day)

        // 2025-03-21 == 1404/01/01 (1403 was a leap year with 30 Esfand!)
        val nowruz1404 = JalaliCalendar.gregorianToJalali(2025, 3, 21)
        assertEquals(1404, nowruz1404.year)
        assertEquals(1, nowruz1404.month)
        assertEquals(1, nowruz1404.day)
    }

    @Test
    fun formatRemainingVolumeSentence_matchesExactPersianPhrase() {
        val gb = 1024L * 1024L * 1024L
        val sentence = JalaliCalendar.formatRemainingVolumeSentence(
            uploadBytes = 8L * gb,
            downloadBytes = 30L * gb,
            totalBytes = 50L * gb
        )
        assertEquals("۱۲ گیگ از ۵۰ گیگ باقی مونده", sentence)
    }

    @Test
    fun formatRemainingDays_matchesExactPersianPhrase() {
        val now = 1_700_000_000_000L
        val expireSec = (now / 1000L) + (23L * 86400L) + 3600L
        val daysText = JalaliCalendar.formatRemainingDays(expireSec, now)
        assertEquals("۲۳ روز تا پایان", daysText)
        assertTrue(JalaliCalendar.isExpired((now / 1000L) - 10L, now))
    }
}
