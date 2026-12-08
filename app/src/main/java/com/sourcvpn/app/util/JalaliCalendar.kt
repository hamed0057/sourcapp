package com.sourcvpn.app.util

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max

/**
 * Accurate Gregorian <-> Jalali (Persian / Shamsi) calendar converter and Persian formatters.
 * Uses the standard astronomical/Borkowski integer algorithm (zero external dependencies).
 */
object JalaliCalendar {

    data class JalaliDate(
        val year: Int,
        val month: Int,
        val day: Int,
        val hour: Int = 0,
        val minute: Int = 0
    )

    private val persianMonths = arrayOf(
        "فروردین", "اردیبهشت", "خرداد",
        "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر",
        "دی", "بهمن", "اسفند"
    )

    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(persianDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toPersianDigits(number: Long): String = toPersianDigits(number.toString())
    fun toPersianDigits(number: Int): String = toPersianDigits(number.toString())

    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): JalaliDate {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) +
            ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return JalaliDate(jy, jm, jd)
    }

    fun fromEpochMillis(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getTimeZone("Asia/Tehran")
    ): JalaliDate {
        val cal = Calendar.getInstance(timeZone)
        cal.timeInMillis = epochMillis
        val base = gregorianToJalali(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        return base.copy(
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE)
        )
    }

    fun formatDateNumeric(epochMillis: Long): String {
        if (epochMillis <= 0L) return "نامحدود"
        val j = fromEpochMillis(epochMillis)
        val raw = String.format(Locale.US, "%04d/%02d/%02d", j.year, j.month, j.day)
        return toPersianDigits(raw)
    }

    fun formatDateVerbose(epochMillis: Long): String {
        if (epochMillis <= 0L) return "نامحدود"
        val j = fromEpochMillis(epochMillis)
        val monthName = persianMonths.getOrElse(j.month - 1) { "" }
        return toPersianDigits("${j.day} $monthName ${j.year}")
    }

    fun formatDateTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "هرگز"
        val j = fromEpochMillis(epochMillis)
        val raw = String.format(
            Locale.US,
            "%04d/%02d/%02d - %02d:%02d",
            j.year, j.month, j.day, j.hour, j.minute
        )
        return toPersianDigits(raw)
    }

    fun formatRelativeLastUpdated(lastUpdatedMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (lastUpdatedMillis <= 0L) return "به‌روزرسانی نشده"
        val diffSec = max(0L, (nowMillis - lastUpdatedMillis) / 1000L)
        return when {
            diffSec < 60 -> "لحظاتی پیش"
            diffSec < 3600 -> "${toPersianDigits(diffSec / 60)} دقیقه پیش"
            diffSec < 86400 -> "${toPersianDigits(diffSec / 3600)} ساعت پیش"
            else -> formatDateTime(lastUpdatedMillis)
        }
    }

    fun formatRemainingDays(expireEpochSeconds: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (expireEpochSeconds <= 0L) return "مدت نامحدود"
        val expireMillis = expireEpochSeconds * 1000L
        val diffMillis = expireMillis - nowMillis
        if (diffMillis <= 0L) return "منقضی شده"
        val totalHours = diffMillis / (1000L * 3600L)
        val days = totalHours / 24L
        return when {
            days >= 1L -> "${toPersianDigits(days)} روز تا پایان"
            totalHours >= 1L -> "${toPersianDigits(totalHours)} ساعت تا پایان"
            else -> "کمتر از ۱ ساعت تا پایان"
        }
    }

    fun isExpired(expireEpochSeconds: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return expireEpochSeconds > 0L && (expireEpochSeconds * 1000L) <= nowMillis
    }

    /**
     * Formats bytes in natural Persian, e.g. "۱۲ گیگ", "۱۲.۵ گیگ", "۴۵۰ مگ"
     */
    fun formatDataSizeShort(bytes: Long): String {
        val safe = max(0L, bytes)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        val tb = gb * 1024.0

        val raw = when {
            safe >= tb -> formatSmartNumber(safe / tb) + " ترابایت"
            safe >= gb -> formatSmartNumber(safe / gb) + " گیگ"
            safe >= mb -> formatSmartNumber(safe / mb) + " مگ"
            safe >= kb -> formatSmartNumber(safe / kb) + " کیلوبایت"
            else -> "$safe بایت"
        }
        return toPersianDigits(raw)
    }

    private fun formatSmartNumber(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        return if (abs(rounded - rounded.toLong().toDouble()) < 0.05) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.1f", rounded)
        }
    }

    /**
     * Exact user-requested style: "۱۲ گیگ از ۵۰ گیگ باقی مونده"
     */
    fun formatRemainingVolumeSentence(uploadBytes: Long, downloadBytes: Long, totalBytes: Long): String {
        val used = max(0L, uploadBytes) + max(0L, downloadBytes)
        if (totalBytes <= 0L) {
            return if (used > 0L) {
                "حجم نامحدود (${formatDataSizeShort(used)} مصرف‌شده)"
            } else {
                "حجم نامحدود"
            }
        }
        val remaining = max(0L, totalBytes - used)
        if (remaining == 0L) {
            return "حجم تمام شده (از ${formatDataSizeShort(totalBytes)})"
        }
        return "${formatDataSizeShort(remaining)} از ${formatDataSizeShort(totalBytes)} باقی مونده"
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        val safe = max(0L, bytesPerSecond)
        val raw = when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.0f KB/s", safe / 1024.0)
            else -> "$safe B/s"
        }
        // Unicode LTR isolate prevents RTL bidi reversal (e.g. "B/s 615") inside Persian UI
        return "\u2066$raw\u2069"
    }

    fun formatDuration(durationMillis: Long): String {
        val totalSeconds = max(0L, durationMillis / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val raw = String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        return toPersianDigits(raw)
    }
}
