package com.sourcvpn.app.util

import com.sourcvpn.app.data.model.AppLanguage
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
        nowMillis: Long = System.currentTimeMillis(),
        language: AppLanguage = AppLanguage.FA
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
                    reasons += when (language) {
                        AppLanguage.EN -> "Your subscription has expired."
                        AppLanguage.RU -> "Срок действия вашей подписки истёк."
                        AppLanguage.FA -> "مهلت زمانی اشتراک به پایان رسیده است."
                    }
                } else if (diffMillis <= TWO_DAYS_MILLIS) {
                    val totalHours = diffMillis / (1000L * 3600L)
                    val days = totalHours / 24L
                    val timeText = when (language) {
                        AppLanguage.EN -> when {
                            days >= 1L -> "Only $days day(s) left before expiration."
                            totalHours >= 1L -> "Only $totalHours hour(s) left before expiration."
                            else -> "Less than 1 hour left before expiration."
                        }
                        AppLanguage.RU -> when {
                            days >= 1L -> "Осталось всего $days дн. до окончания подписки."
                            totalHours >= 1L -> "Осталось всего $totalHours ч. до окончания подписки."
                            else -> "Осталось менее 1 часа до окончания подписки."
                        }
                        AppLanguage.FA -> when {
                            days >= 1L -> "فقط ${JalaliCalendar.toPersianDigits(days)} روز تا پایان اشتراک باقی مانده است."
                            totalHours >= 1L -> "فقط ${JalaliCalendar.toPersianDigits(totalHours)} ساعت تا پایان اشتراک باقی مانده است."
                            else -> "کمتر از ۱ ساعت تا پایان اشتراک باقی مانده است."
                        }
                    }
                    reasons += timeText
                }
            }

            if (sub.totalBytes > 0L && sub.remainingProgress <= LOW_VOLUME_RATIO) {
                val remaining = sub.remainingBytes
                if (remaining <= 0L) {
                    reasons += when (language) {
                        AppLanguage.EN -> "Your traffic quota has run out."
                        AppLanguage.RU -> "Трафик подписки полностью израсходован."
                        AppLanguage.FA -> "حجم این اشتراک به پایان رسیده است."
                    }
                } else {
                    val remStr = JalaliCalendar.formatDataSizeShort(remaining, language)
                    val totStr = JalaliCalendar.formatDataSizeShort(sub.totalBytes, language)
                    reasons += when (language) {
                        AppLanguage.EN -> "Only $remStr of $totStr traffic remaining."
                        AppLanguage.RU -> "Осталось всего $remStr из $totStr трафика."
                        AppLanguage.FA -> "فقط $remStr از $totStr حجم اشتراک باقی مانده است."
                    }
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
