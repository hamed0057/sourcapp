package com.sourcvpn.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import com.sourcvpn.app.MainActivity
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.data.model.VpnRuntimeStatus
import com.sourcvpn.app.data.repository.SourcRepository
import com.sourcvpn.app.vpn.SourcVpnService
import com.sourcvpn.app.vpn.VpnStateHolder

enum class SourcWidgetStyle(
    val titleFa: String,
    val sizeBadge: String,
    val subtitleFa: String,
    val providerClass: Class<out AppWidgetProvider>
) {
    CLASSIC_BAR(
        titleFa = "نوار کلاسیک",
        sizeBadge = "۴×۱",
        subtitleFa = "لوگو، وضعیت اتصال، سرور فعال، حجم و دکمه قطع/وصل",
        providerClass = SourcVpnWidgetProvider::class.java
    ),
    POWER_ORB(
        titleFa = "دکمه دایره‌ای مینی‌مال",
        sizeBadge = "۲×۲",
        subtitleFa = "کارت مربعی جمع‌وجور با دکمه پاور نئونی درخشان در مرکز",
        providerClass = SourcVpnOrbWidgetProvider::class.java
    ),
    PRO_DASHBOARD(
        titleFa = "داشبورد کامل و مصرف",
        sizeBadge = "۴×۲",
        subtitleFa = "وضعیت اتصال، موقعیت خروجی، پینگ، نوار پیشرفت حجم و روزهای باقی‌مانده",
        providerClass = SourcVpnDashboardWidgetProvider::class.java
    ),
    FROSTED_GLASS(
        titleFa = "کپسول شیشه‌ای نیمه‌شفاف",
        sizeBadge = "۴×۱",
        subtitleFa = "طراحی شیشه‌ای گرد و مینیمال با دکمه پاور دایره‌ای (مناسب همه والپیپرها)",
        providerClass = SourcVpnGlassWidgetProvider::class.java
    );

    fun localizedTitle(lang: AppLanguage): String = when (lang) {
        AppLanguage.FA -> titleFa
        AppLanguage.EN -> when (this) {
            CLASSIC_BAR -> "Classic Bar"
            POWER_ORB -> "Minimal Neon Orb"
            PRO_DASHBOARD -> "Full Dashboard & Quota"
            FROSTED_GLASS -> "Frosted Glass Pill"
        }
        AppLanguage.RU -> when (this) {
            CLASSIC_BAR -> "Классическая панель"
            POWER_ORB -> "Неоновая кнопка"
            PRO_DASHBOARD -> "Полный дашборд"
            FROSTED_GLASS -> "Стеклянная капсула"
        }
    }

    fun localizedSubtitle(lang: AppLanguage): String = when (lang) {
        AppLanguage.FA -> subtitleFa
        AppLanguage.EN -> when (this) {
            CLASSIC_BAR -> "Logo, connection status, active server, remaining traffic & toggle"
            POWER_ORB -> "Compact square card with a glowing neon power button"
            PRO_DASHBOARD -> "Status, exit location, ping, quota progress bar & days left"
            FROSTED_GLASS -> "Translucent rounded capsule with circular power toggle"
        }
        AppLanguage.RU -> when (this) {
            CLASSIC_BAR -> "Логотип, статус, сервер, остаток трафика и кнопка"
            POWER_ORB -> "Компактная квадратная карточка с неоновой кнопкой"
            PRO_DASHBOARD -> "Статус, локация, пинг, шкала трафика и дни"
            FROSTED_GLASS -> "Полупрозрачная капсула с круглой кнопкой питания"
        }
    }

    fun localizedSizeBadge(lang: AppLanguage): String = when (lang) {
        AppLanguage.FA -> sizeBadge
        else -> when (this) {
            CLASSIC_BAR, FROSTED_GLASS -> "4×1"
            POWER_ORB -> "2×2"
            PRO_DASHBOARD -> "4×2"
        }
    }
}

data class WidgetSnapshot(
    val status: VpnRuntimeStatus,
    val selectedServer: ServerConfig?,
    val selectedSub: SubscriptionGroup?,
    val language: AppLanguage = AppLanguage.FA
)

object SourcWidgetHelper {

    const val ACTION_TOGGLE_VPN = "com.sourcvpn.app.widget.ACTION_TOGGLE_VPN"

    fun tr(lang: AppLanguage, fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }

    fun readSnapshot(context: Context): WidgetSnapshot {
        val status = VpnStateHolder.status.value
        val persisted = SourcRepository.getInstance(context.applicationContext).state.value
        val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()
        val selectedSub = selectedServer?.let { srv ->
            persisted.subscriptions.firstOrNull { it.id == srv.subscriptionId }
        }
        return WidgetSnapshot(status, selectedServer, selectedSub, persisted.settings.language)
    }

    fun handleToggleAction(context: Context) {
        val appCtx = context.applicationContext
        val currentStatus = VpnStateHolder.status.value
        if (currentStatus.isActiveOrBusy) {
            SourcVpnService.stopDisconnect(appCtx)
            refreshAllWidgets(appCtx)
            return
        }

        val repo = SourcRepository.getInstance(appCtx)
        val persisted = repo.state.value
        val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()

        val vpnPrepareNeeded = try {
            VpnService.prepare(appCtx) != null
        } catch (_: Throwable) {
            true
        }

        if (selectedServer != null && persisted.settings.hasAcceptedVpnDisclosure && !vpnPrepareNeeded) {
            val sub = persisted.subscriptions.firstOrNull { it.id == selectedServer.subscriptionId }
            val targetId = if (sub != null && sub.isStaticIp && sub.pinnedServerId != null &&
                persisted.servers.any { it.id == sub.pinnedServerId }
            ) {
                sub.pinnedServerId
            } else {
                selectedServer.id
            }
            SourcVpnService.startConnect(appCtx, targetId)
            refreshAllWidgets(appCtx)
        } else {
            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_AUTO_CONNECT_FROM_TILE, true)
            }
            try {
                appCtx.startActivity(openIntent)
            } catch (_: Throwable) {
            }
        }
    }

    fun openAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun togglePendingIntent(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, providerClass).apply {
            action = ACTION_TOGGLE_VPN
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshAllWidgets(context: Context) {
        val appCtx = context.applicationContext
        val mgr = try {
            AppWidgetManager.getInstance(appCtx)
        } catch (_: Throwable) {
            null
        } ?: return

        SourcVpnWidgetProvider.updateAllInstances(appCtx, mgr)
        SourcVpnOrbWidgetProvider.updateAllInstances(appCtx, mgr)
        SourcVpnDashboardWidgetProvider.updateAllInstances(appCtx, mgr)
        SourcVpnGlassWidgetProvider.updateAllInstances(appCtx, mgr)
    }

    fun requestPinWidgetStyle(
        context: Context,
        style: SourcWidgetStyle,
        onMessage: (String) -> Unit
    ) {
        val lang = SourcRepository.getInstance(context.applicationContext).state.value.settings.language
        val title = style.localizedTitle(lang)
        try {
            val mgr = AppWidgetManager.getInstance(context.applicationContext)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr != null && mgr.isRequestPinAppWidgetSupported) {
                val provider = ComponentName(context.applicationContext, style.providerClass)
                if (mgr.requestPinAppWidget(provider, null, null)) {
                    onMessage(
                        tr(
                            lang,
                            "درخواست افزودن ویجت «$title» ارسال شد.",
                            "Pin request sent for \"$title\" widget.",
                            "Запрос на добавление виджета «$title» отправлен."
                        )
                    )
                    return
                }
            }
        } catch (_: Throwable) {
        }
        onMessage(
            tr(
                lang,
                "انگشت خود را روی صفحه اصلی گوشی نگه دارید، بخش ویجت‌ها (Widgets) را باز کرده و «SourcVPN · $title» را انتخاب کنید.",
                "Long-press your home screen, open Widgets, and pick \"SourcVPN · $title\".",
                "Удерживайте главный экран, откройте «Виджеты» и выберите «SourcVPN · $title»."
            )
        )
    }
}
