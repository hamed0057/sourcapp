package com.sourcvpn.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.sourcvpn.app.R
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.util.JalaliCalendar
import kotlin.math.roundToInt

/**
 * Widget Style 3: Pro Dashboard Card (4x2 with Status, Server, Ping, Location & Quota Progress Bar)
 */
class SourcVpnDashboardWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == SourcWidgetHelper.ACTION_TOGGLE_VPN) {
            SourcWidgetHelper.handleToggleAction(context)
        }
    }

    companion object {
        fun updateAllInstances(context: Context, mgr: AppWidgetManager) {
            try {
                val ids = mgr.getAppWidgetIds(ComponentName(context, SourcVpnDashboardWidgetProvider::class.java))
                ids?.forEach { updateSingleWidget(context, mgr, it) }
            } catch (_: Throwable) {
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_sourc_dashboard)
            val snap = SourcWidgetHelper.readSnapshot(context)
            val status = snap.status
            val selectedServer = snap.selectedServer
            val selectedSub = snap.selectedSub
            val lang = snap.language
            val tr = { fa: String, en: String, ru: String -> SourcWidgetHelper.tr(lang, fa, en, ru) }

            when (status.state) {
                VpnConnectionState.CONNECTED_VERIFIED -> {
                    views.setTextViewText(R.id.dashStatusText, tr("متصل · عبور ترافیک تایید شد", "Connected · Traffic Verified", "Подключено · Трафик подтверждён"))
                    views.setTextColor(R.id.dashStatusText, Color.parseColor("#00E5B0"))
                    val loc = ExitLocationResolver.formatLocalizedExitLocation(
                        status.exitCountryCode,
                        status.exitCityRaw,
                        status.exitLocationDisplayFa,
                        lang
                    ).ifBlank { tr("تونل رمزنگاری‌شده فعال", "Encrypted tunnel active", "Зашифрованный туннель активен") }
                    views.setTextViewText(R.id.dashLocationText, loc)
                    views.setTextViewText(R.id.dashToggleBtn, tr("قطع", "Stop", "Стоп"))
                    views.setTextColor(R.id.dashToggleBtn, Color.parseColor("#FCA5A5"))
                    views.setInt(R.id.dashToggleBtn, "setBackgroundResource", R.drawable.widget_btn_disconnect)
                }

                VpnConnectionState.CONNECTED_NO_TRAFFIC -> {
                    views.setTextViewText(R.id.dashStatusText, tr("متصل · بدون عبور ترافیک", "Connected · No Traffic", "Подключено · Нет трафика"))
                    views.setTextColor(R.id.dashStatusText, Color.parseColor("#F59E0B"))
                    views.setTextViewText(R.id.dashLocationText, tr("بررسی سرور یا شبکه", "Check server or network", "Проверьте сервер или сеть"))
                    views.setTextViewText(R.id.dashToggleBtn, tr("قطع", "Stop", "Стоп"))
                    views.setTextColor(R.id.dashToggleBtn, Color.parseColor("#FCA5A5"))
                    views.setInt(R.id.dashToggleBtn, "setBackgroundResource", R.drawable.widget_btn_disconnect)
                }

                VpnConnectionState.CONNECTING,
                VpnConnectionState.VERIFYING_TRAFFIC,
                VpnConnectionState.RECONNECTING_STATIC_IP -> {
                    views.setTextViewText(R.id.dashStatusText, tr("در حال اتصال...", "Connecting...", "Подключение..."))
                    views.setTextColor(R.id.dashStatusText, Color.parseColor("#22D3EE"))
                    views.setTextViewText(R.id.dashLocationText, tr("راه‌اندازی تونل Xray", "Starting Xray tunnel", "Запуск туннеля Xray"))
                    views.setTextViewText(R.id.dashToggleBtn, tr("لغو", "Cancel", "Отмена"))
                    views.setTextColor(R.id.dashToggleBtn, Color.parseColor("#FDE68A"))
                    views.setInt(R.id.dashToggleBtn, "setBackgroundResource", R.drawable.widget_btn_busy)
                }

                VpnConnectionState.DISCONNECTED,
                VpnConnectionState.ERROR -> {
                    views.setTextViewText(R.id.dashStatusText, tr("SourcVPN · قطع", "SourcVPN · Disconnected", "SourcVPN · Отключено"))
                    views.setTextColor(R.id.dashStatusText, Color.parseColor("#F1F5F9"))
                    views.setTextViewText(R.id.dashLocationText, tr("برای اتصال امن ضربه بزنید", "Tap to connect securely", "Нажмите для подключения"))
                    views.setTextViewText(R.id.dashToggleBtn, tr("اتصال", "Connect", "Вкл"))
                    views.setTextColor(R.id.dashToggleBtn, Color.parseColor("#04221B"))
                    views.setInt(R.id.dashToggleBtn, "setBackgroundResource", R.drawable.widget_btn_connect)
                }
            }

            // Middle tile: active server + live ping
            val srvName = status.activeServerName.ifBlank {
                selectedServer?.name ?: tr("سروری انتخاب نشده", "No server selected", "Сервер не выбран")
            }
            views.setTextViewText(R.id.dashServerName, srvName)
            val effPing = when {
                status.verifiedLatencyMs != null && status.verifiedLatencyMs > 0 -> status.verifiedLatencyMs
                selectedServer?.lastPingMs != null && selectedServer.lastPingMs > 0 -> selectedServer.lastPingMs
                else -> null
            }
            if (effPing != null) {
                val pingNum = if (lang == AppLanguage.FA) JalaliCalendar.toPersianDigits(effPing) else effPing.toString()
                views.setTextViewText(R.id.dashPingText, "$pingNum ms")
                val pingColor = when {
                    effPing <= 250 -> "#00E5B0"
                    effPing <= 600 -> "#F59E0B"
                    else -> "#EF4444"
                }
                views.setTextColor(R.id.dashPingText, Color.parseColor(pingColor))
                views.setViewVisibility(R.id.dashPingText, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.dashPingText, View.GONE)
            }

            // Bottom quota section with progress bar
            if (selectedSub != null && !selectedSub.isStandalone) {
                val volSentence = JalaliCalendar.formatRemainingVolumeSentence(
                    selectedSub.uploadBytes,
                    selectedSub.downloadBytes,
                    selectedSub.totalBytes,
                    lang
                )
                views.setTextViewText(R.id.dashQuotaText, volSentence)
                val daysText = JalaliCalendar.formatRemainingDays(selectedSub.expireTimestampSeconds, language = lang)
                views.setTextViewText(R.id.dashDaysText, daysText)
                val expired = JalaliCalendar.isExpired(selectedSub.expireTimestampSeconds)
                views.setTextColor(R.id.dashDaysText, Color.parseColor(if (expired) "#EF4444" else "#22D3EE"))

                if (selectedSub.totalBytes > 0L) {
                    val pct = (selectedSub.remainingProgress * 100f).roundToInt().coerceIn(0, 100)
                    views.setProgressBar(R.id.dashQuotaProgress, 100, pct, false)
                    views.setViewVisibility(R.id.dashQuotaProgress, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.dashQuotaProgress, View.GONE)
                }
                views.setViewVisibility(R.id.dashQuotaBox, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.dashQuotaBox, View.GONE)
            }

            val openPending = SourcWidgetHelper.openAppPendingIntent(context, 3301)
            views.setOnClickPendingIntent(R.id.dashLogo, openPending)
            views.setOnClickPendingIntent(R.id.dashHeaderInfo, openPending)
            views.setOnClickPendingIntent(R.id.dashServerTile, openPending)
            views.setOnClickPendingIntent(R.id.dashQuotaBox, openPending)
            views.setOnClickPendingIntent(
                R.id.dashToggleBtn,
                SourcWidgetHelper.togglePendingIntent(context, SourcVpnDashboardWidgetProvider::class.java, 3302)
            )

            try {
                mgr.updateAppWidget(widgetId, views)
            } catch (_: Throwable) {
            }
        }
    }
}
