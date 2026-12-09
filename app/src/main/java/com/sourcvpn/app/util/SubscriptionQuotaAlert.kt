package com.sourcvpn.app.util

import com.sourcvpn.app.data.model.SubscriptionGroup

data class QuotaExpiryAlert(
    val subscriptionId: String,
    val subscriptionName: String,
    val cycleKey: String,
    val reasonsFa: List<String>
)

/**
 * Evaluates non-standalone subscriptions and returns a one-time popup alert if
 * remaining volume is <= 15% OR remaining validity is <= 2 days (48 hours).
 * Cycle key includes expireTimestampSeconds + totalBytes so renewing a subscription
 * automatically re-enables reminders for the next billing cycle.
 */
object SubscriptionQuotaAlert {

    private const val TWO_DAYS_MILLIS = 2L * 24L * 3600L * 1000L
    private const val LOW_VOLUME_RATIO = 0.15f

    fun buildCycleKey(sub: SubscriptionGroup): String {
        return "${sub.id}|${sub.expireTimestampSeconds}|${sub.totalBytes}"
    }

    fun findPendingAlert(
        subscriptions: List<SubscriptionGroup>,
        permanentlyDismissedKeys: Set<String>,
        sessionDismissedSubIds: Set<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): QuotaExpiryAlert? {
        for (sub in subscriptions) {
            if (sub.isStandalone) continue
            if (sessionDismissedSubIds.contains(sub.id)) continue

            val cycleKey = buildCycleKey(sub)
            if (permanentlyDismissedKeys.contains(cycleKey)) continue

            val reasons = mutableListOf<String>()

            if (sub.expireTimestampSeconds > 0L) {
                val diffMillis = (sub.expireTimestampSeconds * 1000L) - nowMillis
                if (diffMillis <= 0L) {
                    reasons += "مهلت زمانی اشتراک به پایان رسیده است."
                } else if (diffMillis <= TWO_DAYS_MILLIS) {
                    val totalHours = diffMillis / (1000L * 3600L)
                    val days = totalHours / 24L
                    val timeText = when {
                        days >= 1L -> "فقط ${JalaliCalendar.toPersianDigits(days)} روز تا پایان اشتراک باقی مانده است."
                        totalHours >= 1L -> "فقط ${JalaliCalendar.toPersianDigits(totalHours)} ساعت تا پایان اشتراک باقی مانده است."
                        else -> "کمتر از ۱ ساعت تا پایان اشتراک باقی مانده است."
                    }
                    reasons += timeText
                }
            }

            if (sub.totalBytes > 0L && sub.remainingProgress <= LOW_VOLUME_RATIO) {
                val remaining = sub.remainingBytes
                if (remaining <= 0L) {
                    reasons += "حجم این اشتراک به پایان رسیده است."
                } else {
                    val remStr = JalaliCalendar.formatDataSizeShort(remaining)
                    val totStr = JalaliCalendar.formatDataSizeShort(sub.totalBytes)
                    reasons += "فقط $remStr از $totStr حجم اشتراک باقی مانده است."
                }
            }

            if (reasons.isNotEmpty()) {
                return QuotaExpiryAlert(
                    subscriptionId = sub.id,
                    subscriptionName = sub.name,
                    cycleKey = cycleKey,
                    reasonsFa = reasons
                )
            }
        }
        return null
    }
}
