package com.sourcvpn.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import com.sourcvpn.app.MainActivity
import com.sourcvpn.app.R
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.data.repository.SourcRepository
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.SourcVpnService
import com.sourcvpn.app.vpn.VpnStateHolder

/**
 * Compact, modern Home Screen Widget for SourcVPN:
 * - One-tap Connect / Disconnect without opening the app (when VPN consent already granted)
 * - Displays live connection state, active server, and remaining subscription quota/days
 */
class SourcVpnWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_VPN) {
            handleToggleAction(context.applicationContext)
        }
    }

    private fun handleToggleAction(context: Context) {
        val currentStatus = VpnStateHolder.status.value
        if (currentStatus.isActiveOrBusy) {
            SourcVpnService.stopDisconnect(context)
            requestWidgetRefresh(context)
            return
        }

        val repo = SourcRepository.getInstance(context)
        val persisted = repo.state.value
        val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()

        val vpnPrepareNeeded = try {
            VpnService.prepare(context) != null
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
            SourcVpnService.startConnect(context, targetId)
            requestWidgetRefresh(context)
        } else {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_AUTO_CONNECT_FROM_TILE, true)
            }
            try {
                context.startActivity(openIntent)
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_VPN = "com.sourcvpn.app.widget.ACTION_TOGGLE_VPN"

        fun requestWidgetRefresh(context: Context) {
            try {
                val appCtx = context.applicationContext
                val mgr = AppWidgetManager.getInstance(appCtx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, SourcVpnWidgetProvider::class.java))
                if (ids != null && ids.isNotEmpty()) {
                    for (id in ids) {
                        updateSingleWidget(appCtx, mgr, id)
                    }
                }
            } catch (_: Throwable) {
            }
        }

        fun requestPinWidget(context: Context, onMessage: (String) -> Unit) {
            try {
                val mgr = AppWidgetManager.getInstance(context.applicationContext)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr != null && mgr.isRequestPinAppWidgetSupported) {
                    val provider = ComponentName(context.applicationContext, SourcVpnWidgetProvider::class.java)
                    val ok = mgr.requestPinAppWidget(provider, null, null)
                    if (ok) {
                        onMessage("درخواست افزودن ویجت SourcVPN ارسال شد.")
                        return
                    }
                }
            } catch (_: Throwable) {
            }
            onMessage("انگشت خود را روی فضای خالی صفحه اصلی گوشی نگه دارید، بخش ویجت‌ها (Widgets) را باز کرده و SourcVPN را اضافه کنید.")
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_sourc_vpn)
            val status = VpnStateHolder.status.value
            val persisted = SourcRepository.getInstance(context).state.value
            val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
                ?: persisted.servers.firstOrNull()
            val selectedSub = selectedServer?.let { srv ->
                persisted.subscriptions.firstOrNull { it.id == srv.subscriptionId }
            }

            // Status line + Button style
            when (status.state) {
                VpnConnectionState.CONNECTED_VERIFIED -> {
                    val loc = status.exitLocationDisplayFa?.takeIf { it.isNotBlank() }
                    views.setTextViewText(
                        R.id.widgetStatusText,
                        if (loc != null) "متصل · $loc" else "متصل · ایمن"
                    )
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

            // Server name line
            val srvName = status.activeServerName.ifBlank { selectedServer?.name ?: "سروری انتخاب نشده" }
            views.setTextViewText(R.id.widgetServerText, srvName)

            // Remaining quota & days line
            if (selectedSub != null && !selectedSub.isStandalone && (selectedSub.totalBytes > 0L || selectedSub.expireTimestampSeconds > 0L)) {
                val parts = mutableListOf<String>()
                if (selectedSub.totalBytes > 0L) {
                    val rem = JalaliCalendar.formatDataSizeShort(selectedSub.remainingBytes)
                    parts += "$rem باقی‌مانده"
                }
                if (selectedSub.expireTimestampSeconds > 0L) {
                    parts += JalaliCalendar.formatRemainingDays(selectedSub.expireTimestampSeconds)
                }
                views.setTextViewText(R.id.widgetQuotaText, parts.joinToString(" · "))
                val isLow = JalaliCalendar.isExpired(selectedSub.expireTimestampSeconds) ||
                    (selectedSub.totalBytes > 0L && selectedSub.remainingProgress <= 0.15f)
                views.setTextColor(
                    R.id.widgetQuotaText,
                    Color.parseColor(if (isLow) "#F59E0B" else "#22D3EE")
                )
                views.setViewVisibility(R.id.widgetQuotaText, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widgetQuotaText, View.GONE)
            }

            // Click info area / logo -> open SourcVPN
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                3101,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetLogo, openPending)
            views.setOnClickPendingIntent(R.id.widgetInfoBox, openPending)

            // Click Connect / Disconnect pill -> toggle VPN directly
            val toggleIntent = Intent(context, SourcVpnWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_VPN
            }
            val togglePending = PendingIntent.getBroadcast(
                context,
                3102,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetToggleBtn, togglePending)

            try {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (_: Throwable) {
            }
        }
    }
}
