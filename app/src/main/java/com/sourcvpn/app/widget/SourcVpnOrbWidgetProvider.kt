package com.sourcvpn.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.sourcvpn.app.R
import com.sourcvpn.app.core.ExitLocationResolver
import com.sourcvpn.app.data.model.VpnConnectionState

/**
 * Widget Style 2: Minimal Power Orb (2x2 Square Neon Glass)
 */
class SourcVpnOrbWidgetProvider : AppWidgetProvider() {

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
                val ids = mgr.getAppWidgetIds(ComponentName(context, SourcVpnOrbWidgetProvider::class.java))
                ids?.forEach { updateSingleWidget(context, mgr, it) }
            } catch (_: Throwable) {
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_sourc_orb)
            val snap = SourcWidgetHelper.readSnapshot(context)
            val status = snap.status
            val selectedServer = snap.selectedServer
            val lang = snap.language
            val tr = { fa: String, en: String, ru: String -> SourcWidgetHelper.tr(lang, fa, en, ru) }

            when (status.state) {
                VpnConnectionState.CONNECTED_VERIFIED -> {
                    views.setImageViewResource(R.id.orbStatusDot, R.drawable.widget_dot_connected)
                    views.setInt(R.id.orbToggleBtn, "setBackgroundResource", R.drawable.widget_orb_connected)
                    views.setInt(R.id.orbPowerIcon, "setColorFilter", Color.parseColor("#04221B"))
                    views.setTextViewText(R.id.orbStatusText, tr("متصل", "Connected", "Подключено"))
                    views.setTextColor(R.id.orbStatusText, Color.parseColor("#00E5B0"))
                    val loc = ExitLocationResolver.formatLocalizedExitLocation(
                        status.exitCountryCode,
                        status.exitCityRaw,
                        status.exitLocationDisplayFa,
                        lang
                    ).takeIf { it.isNotBlank() }
                    val subTxt = loc ?: status.activeServerName.ifBlank { selectedServer?.name ?: tr("ایمن", "Secure", "Защищено") }
                    views.setTextViewText(R.id.orbSubText, subTxt)
                }

                VpnConnectionState.CONNECTED_NO_TRAFFIC -> {
                    views.setImageViewResource(R.id.orbStatusDot, R.drawable.widget_dot_busy)
                    views.setInt(R.id.orbToggleBtn, "setBackgroundResource", R.drawable.widget_orb_busy)
                    views.setInt(R.id.orbPowerIcon, "setColorFilter", Color.parseColor("#FDE68A"))
                    views.setTextViewText(R.id.orbStatusText, tr("بدون ترافیک", "No Traffic", "Нет трафика"))
                    views.setTextColor(R.id.orbStatusText, Color.parseColor("#F59E0B"))
                    views.setTextViewText(R.id.orbSubText, status.activeServerName.ifBlank { selectedServer?.name ?: "" })
                }

                VpnConnectionState.CONNECTING,
                VpnConnectionState.VERIFYING_TRAFFIC,
                VpnConnectionState.RECONNECTING_STATIC_IP -> {
                    views.setImageViewResource(R.id.orbStatusDot, R.drawable.widget_dot_busy)
                    views.setInt(R.id.orbToggleBtn, "setBackgroundResource", R.drawable.widget_orb_busy)
                    views.setInt(R.id.orbPowerIcon, "setColorFilter", Color.parseColor("#FDE68A"))
                    views.setTextViewText(R.id.orbStatusText, tr("در حال اتصال...", "Connecting...", "Подключение..."))
                    views.setTextColor(R.id.orbStatusText, Color.parseColor("#22D3EE"))
                    views.setTextViewText(R.id.orbSubText, status.activeServerName.ifBlank { selectedServer?.name ?: "" })
                }

                VpnConnectionState.DISCONNECTED,
                VpnConnectionState.ERROR -> {
                    views.setImageViewResource(R.id.orbStatusDot, R.drawable.widget_dot_disconnected)
                    views.setInt(R.id.orbToggleBtn, "setBackgroundResource", R.drawable.widget_orb_disconnected)
                    views.setInt(R.id.orbPowerIcon, "setColorFilter", Color.parseColor("#22D3EE"))
                    views.setTextViewText(R.id.orbStatusText, tr("اتصال", "Connect", "Вкл"))
                    views.setTextColor(R.id.orbStatusText, Color.parseColor("#F1F5F9"))
                    views.setTextViewText(
                        R.id.orbSubText,
                        selectedServer?.name ?: tr("سروری انتخاب نشده", "No server", "Нет сервера")
                    )
                }
            }

            val openPending = SourcWidgetHelper.openAppPendingIntent(context, 3201)
            views.setOnClickPendingIntent(R.id.orbWidgetRoot, openPending)
            views.setOnClickPendingIntent(
                R.id.orbToggleBtn,
                SourcWidgetHelper.togglePendingIntent(context, SourcVpnOrbWidgetProvider::class.java, 3202)
            )

            try {
                mgr.updateAppWidget(widgetId, views)
            } catch (_: Throwable) {
            }
        }
    }
}
