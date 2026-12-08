package com.sourcvpn.app.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.SubscriptionManager

/**
 * Reliable OEM-aware launcher for Android APN / Mobile Network settings & Battery Optimization settings.
 * Handles Samsung One UI, Xiaomi MIUI/HyperOS, Huawei/Honor EMUI/MagicOS, and Dual-SIM sub_id extras.
 */
object ApnSettingsLauncher {

    data class LaunchOutcome(
        val opened: Boolean,
        val feedbackFa: String
    )

    fun detectBrandGuideId(): String {
        val brand = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        return when {
            brand.contains("samsung") -> "samsung"
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> "xiaomi"
            brand.contains("huawei") || brand.contains("honor") -> "huawei"
            else -> "aosp"
        }
    }

    private fun getDefaultDataSubId(): Int {
        return try {
            val id = SubscriptionManager.getDefaultDataSubscriptionId()
            if (id != SubscriptionManager.INVALID_SUBSCRIPTION_ID && id >= 0) id else -1
        } catch (_: Throwable) {
            -1
        }
    }

    private fun Intent.withSubIdExtras(subId: Int): Intent {
        if (subId >= 0) {
            putExtra(Settings.EXTRA_SUB_ID, subId)
            putExtra("sub_id", subId)
            putExtra("android.telephony.extra.SUBSCRIPTION_INDEX", subId)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return this
    }

    /**
     * Opens the most reliable Mobile Network / APN settings page for the user's phone brand.
     * On Samsung One UI & Xiaomi HyperOS/MIUI, ACTION_APN_SETTINGS often silently closes without carrier perms,
     * so we route directly to Mobile Networks / Connections where APN is 1 tap away.
     */
    fun openMobileNetworkOrApnSettings(context: Context): LaunchOutcome {
        val brandId = detectBrandGuideId()
        val subId = getDefaultDataSubId()

        val candidates: List<Pair<Intent, String>> = when (brandId) {
            "samsung" -> listOf(
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات «شبکه‌های تلفن همراه» باز شد — روی «نام نقاط دسترسی (APN)» بزنید.",
                Intent().setComponent(
                    ComponentName("com.android.settings", "com.android.settings.Settings\$ConnectionsSettingsActivity")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات «اتصالات» سامسونگ باز شد — وارد «شبکه‌های تلفن همراه» و سپس APN شوید.",
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات شبکه موبایل باز شد — گزینه «نام نقاط دسترسی (APN)» را انتخاب کنید.",
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات شبکه باز شد — وارد «شبکه‌های تلفن همراه» شوید.",
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات گوشی باز شد — مطابق راهنما وارد «اتصالات ← شبکه‌های تلفن همراه ← APN» شوید."
            )

            "xiaomi" -> listOf(
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات «سیم‌کارت و شبکه‌های موبایل» باز شد — روی سیم‌کارت اینترنت و سپس «نام نقاط دسترسی (APN)» بزنید.",
                Intent().setComponent(
                    ComponentName("com.android.phone", "com.android.phone.MobileNetworkSettings")
                ).withSubIdExtras(subId) to
                    "تنظیمات شبکه موبایل باز شد — روی «نام نقاط دسترسی (APN)» بزنید.",
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات اپراتور و شبکه باز شد — وارد بخش APN شوید.",
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات شبکه باز شد — وارد بخش سیم‌کارت و APN شوید.",
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات گوشی باز شد — مطابق راهنمای شیائومی وارد «شبکه‌های تلفن همراه» شوید."
            )

            "huawei" -> listOf(
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات شبکه تلفن همراه باز شد — وارد «داده تلفن همراه ← نام نقاط دسترسی (APN)» شوید.",
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات شبکه تلفن همراه باز شد — وارد بخش APN شوید.",
                Intent(Settings.ACTION_APN_SETTINGS).withSubIdExtras(subId) to
                    "صفحه تنظیمات APN باز شد.",
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات شبکه باز شد.",
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات گوشی باز شد — مطابق راهنمای هواوی پیش بروید."
            )

            else -> listOf(
                Intent(Settings.ACTION_APN_SETTINGS).withSubIdExtras(subId) to
                    "صفحه تنظیمات APN باز شد.",
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات شبکه موبایل باز شد — به پایین اسکرول کرده و «Access Point Names» را بزنید.",
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).withSubIdExtras(subId) to
                    "تنظیمات شبکه موبایل باز شد — گزینه APN را انتخاب کنید.",
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات شبکه و اینترنت باز شد.",
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) to
                    "تنظیمات گوشی باز شد."
            )
        }

        for ((intent, message) in candidates) {
            try {
                context.startActivity(intent)
                return LaunchOutcome(true, message)
            } catch (_: Throwable) {
            }
        }
        return LaunchOutcome(false, "لطفاً تنظیمات گوشی را باز کرده و مطابق مراحل بالا وارد APN شوید.")
    }

    /**
     * Directly tries ACTION_APN_SETTINGS with active data SIM sub_id; falls back cleanly to Mobile Networks if blocked.
     */
    fun openDirectApnPageWithFallback(context: Context): LaunchOutcome {
        val subId = getDefaultDataSubId()
        try {
            val apnIntent = Intent(Settings.ACTION_APN_SETTINGS).withSubIdExtras(subId)
            context.startActivity(apnIntent)
            return LaunchOutcome(true, "صفحه APN باز شد. اگر صفحه خالی بود از دکمه «تنظیمات شبکه موبایل» استفاده کنید.")
        } catch (_: Throwable) {
            return openMobileNetworkOrApnSettings(context)
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Throwable) {
            false
        }
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val intents = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        for (it in intents) {
            try {
                context.startActivity(it)
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }
}
