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
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.util.JalaliCalendar

/**
 * Widget Style 1: Classic Compact Bar (4x1)
 */
class SourcVpnWidgetProvider : AppWidgetProvider() {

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
        fun requestWidgetRefresh(context: Context) {
            SourcWidgetHelper.refreshAllWidgets(context)
        }

        fun updateAllInstances(context: Context, mgr: AppWidgetManager) {
            try {
                val ids = mgr.getAppWidgetIds(ComponentName(context, SourcVpnWidgetProvider::class.java))
                ids?.forEach { updateSingleWidget(context, mgr, it) }
            } catch (_: Throwable) {
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_sourc_vpn)
            val snap = SourcWidgetHelper.readSnapshot(context)
            val status = snap.status
            val selectedServer = snap.selectedServer
            val selectedSub = snap.selectedSub

            when (status.state) {
                VpnConnectionState.CONNECTED_VERIFIED -> {
                    val loc = status.exitLocationDisplayFa?.takeIf { it.isNotBlank() }
                    views.setTextViewText(R.id.widgetStatusText, if (loc != null) "متصل · $loc" else "متصل · ایمن")
                    views.setTextColor(R.id.widgetStatusText, Color.parseColor("#00E5B0"))
                    views.setTextViewText(R.id.widgetToggleBtn, "قطع")
                    views.setTextColor(R.id.widgetToggleBtn, Color.parseColor("#FCA5A5"))
                    views.setInt(R.id.widgetToggleBtn, "setBackgroundResource", R.drawable.widget_btn_disconnect)
                }

                VpnConnectionState.CONNECTED_NO_TRAFFIC -> {
                    views.setTextViewText(R.id.widgetStatusText, "متصل · بدون ترافیک")
                    views.setTextColor(R.id.widgetStatusText, Color.parseColor("#F59E0B"))
                    views.setTextViewText(R.id.widgetToggleBtn, "قطع")
                    views.setTextColor(R.id.widgetToggleBtn, Color.parseColor("#FCA5A5"))
                    views.setInt(R.id.widgetToggleBtn, "setBackgroundResource", R.drawable.widget_btn_disconnect)
                }

                VpnConnectionState.CONNECTING,
                VpnConnectionState.VERIFYING_TRAFFIC,
                VpnConnectionState.RECONNECTING_STATIC_IP -> {
                    views.setTextViewText(R.id.widgetStatusText, "در حال اتصال...")
                    views.setTextColor(R.id.widgetStatusText, Color.parseColor("#22D3EE"))
                    views.setTextViewText(R.id.widgetToggleBtn, "لغو")
                    views.setTextColor(R.id.widgetToggleBtn, Color.parseColor("#FDE68A"))
                    views.setInt(R.id.widgetToggleBtn, "setBackgroundResource", R.drawable.widget_btn_busy)
                }

                VpnConnectionState.DISCONNECTED,
                VpnConnectionState.ERROR -> {
                    views.setTextViewText(R.id.widgetStatusText, "SourcVPN · قطع")
                    views.setTextColor(R.id.widgetStatusText, Color.parseColor("#F1F5F9"))
                    views.setTextViewText(R.id.widgetToggleBtn, "اتصال")
                    views.setTextColor(R.id.widgetToggleBtn, Color.parseColor("#04221B"))
                    views.setInt(R.id.widgetToggleBtn, "setBackgroundResource", R.drawable.widget_btn_connect)
                }
            }

            val srvName = status.activeServerName.ifBlank { selectedServer?.name ?: "سروری انتخاب نشده" }
            views.setTextViewText(R.id.widgetServerText, srvName)

            if (selectedSub != null && !selectedSub.isStandalone && (selectedSub.totalBytes > 0L || selectedSub.expireTimestampSeconds > 0L)) {
                val parts = mutableListOf<String>()
                if (selectedSub.totalBytes > 0L) {
                    parts += "${JalaliCalendar.formatDataSizeShort(selectedSub.remainingBytes)} باقی‌مانده"
                }
                if (selectedSub.expireTimestampSeconds > 0L) {
                    parts += JalaliCalendar.formatRemainingDays(selectedSub.expireTimestampSeconds)
                }
                views.setTextViewText(R.id.widgetQuotaText, parts.joinToString(" · "))
                val isLow = JalaliCalendar.isExpired(selectedSub.expireTimestampSeconds) ||
                    (selectedSub.totalBytes > 0L && selectedSub.remainingProgress <= 0.15f)
                views.setTextColor(R.id.widgetQuotaText, Color.parseColor(if (isLow) "#F59E0B" else "#22D3EE"))
                views.setViewVisibility(R.id.widgetQuotaText, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widgetQuotaText, View.GONE)
            }

            val openPending = SourcWidgetHelper.openAppPendingIntent(context, 3101)
            views.setOnClickPendingIntent(R.id.widgetLogo, openPending)
            views.setOnClickPendingIntent(R.id.widgetInfoBox, openPending)
            views.setOnClickPendingIntent(
                R.id.widgetToggleBtn,
                SourcWidgetHelper.togglePendingIntent(context, SourcVpnWidgetProvider::class.java, 3102)
            )

            try {
                mgr.updateAppWidget(widgetId, views)
            } catch (_: Throwable) {
            }
        }
    }
}
