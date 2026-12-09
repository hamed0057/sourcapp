package com.sourcvpn.app.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.sourcvpn.app.MainActivity
import com.sourcvpn.app.R
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.data.model.VpnRuntimeStatus
import com.sourcvpn.app.data.repository.SourcRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile (status-bar toggle button) for SourcVPN.
 * Lets users connect/disconnect SourcVPN directly from the phone's notification shade.
 */
class SourcQuickSettingsTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onTileAdded() {
        super.onTileAdded()
        renderTile(VpnStateHolder.status.value)
    }

    override fun onStartListening() {
        super.onStartListening()
        renderTile(VpnStateHolder.status.value)
        statusJob?.cancel()
        statusJob = tileScope.launch {
            VpnStateHolder.status.collect { status ->
                renderTile(status)
            }
        }
    }

    override fun onStopListening() {
        statusJob?.cancel()
        statusJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val currentStatus = VpnStateHolder.status.value
        if (currentStatus.isActiveOrBusy) {
            SourcVpnService.stopDisconnect(applicationContext)
            renderTile(
                currentStatus.copy(
                    state = VpnConnectionState.DISCONNECTED,
                    statusDetailFa = "قطع"
                )
            )
            return
        }

        val repo = SourcRepository.getInstance(applicationContext)
        val persisted = repo.state.value
        val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()

        val vpnPrepareNeeded = try {
            VpnService.prepare(applicationContext) != null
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
            SourcVpnService.startConnect(applicationContext, targetId)
            renderTile(
                currentStatus.copy(
                    state = VpnConnectionState.CONNECTING,
                    activeServerName = selectedServer.name
                )
            )
        } else {
            openMainActivityForConnect()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivityForConnect() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_AUTO_CONNECT_FROM_TILE, true)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    2027,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Throwable) {
            try {
                startActivity(intent)
            } catch (_: Throwable) {
            }
        }
    }

    private fun renderTile(status: VpnRuntimeStatus) {
        val tile = qsTile ?: return
        val repo = SourcRepository.getInstance(applicationContext)
        val persisted = repo.state.value
        val selectedServer = persisted.servers.firstOrNull { it.id == persisted.selectedServerId }
            ?: persisted.servers.firstOrNull()

        tile.label = getString(R.string.app_name)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_vpn_notification)

        when (status.state) {
            VpnConnectionState.CONNECTED_VERIFIED -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = status.activeServerName.ifBlank { "متصل" }
                }
            }

            VpnConnectionState.CONNECTED_NO_TRAFFIC -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "بدون ترافیک"
                }
            }

            VpnConnectionState.CONNECTING,
            VpnConnectionState.VERIFYING_TRAFFIC,
            VpnConnectionState.RECONNECTING_STATIC_IP -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "در حال اتصال..."
                }
            }

            VpnConnectionState.DISCONNECTED,
            VpnConnectionState.ERROR -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = selectedServer?.name ?: "قطع"
                }
            }
        }

        try {
            tile.updateTile()
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun requestTileRefresh(context: Context) {
            try {
                val component = ComponentName(context.applicationContext, SourcQuickSettingsTileService::class.java)
                requestListeningState(context.applicationContext, component)
            } catch (_: Throwable) {
            }
            com.sourcvpn.app.widget.SourcVpnWidgetProvider.requestWidgetRefresh(context.applicationContext)
        }

        /**
         * Prompts the Android 13+ system dialog to pin the SourcVPN tile to Quick Settings,
         * or returns clear Persian guidance on older Android versions.
         */
        fun requestPinQuickSettingsTile(context: Context, onMessage: (String) -> Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val sbm = context.getSystemService(StatusBarManager::class.java)
                if (sbm != null) {
                    val component = ComponentName(context.applicationContext, SourcQuickSettingsTileService::class.java)
                    val icon = Icon.createWithResource(context, R.drawable.ic_vpn_notification)
                    try {
                        sbm.requestAddTileService(
                            component,
                            context.getString(R.string.app_name),
                            icon,
                            context.mainExecutor
                        ) { resultCode ->
                            when (resultCode) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    onMessage("دکمه SourcVPN به نوار وضعیت گوشی اضافه شد.")
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    onMessage("دکمه SourcVPN از قبل در نوار وضعیت گوشی شما وجود دارد.")
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                                    onMessage("افزودن دکمه لغو شد.")
                                else ->
                                    onMessage("از بخش ویرایش نوار وضعیت گوشی می‌توانید دکمه SourcVPN را اضافه کنید.")
                            }
                        }
                        return
                    } catch (_: Throwable) {
                    }
                }
            }
            onMessage("نوار وضعیت بالای گوشی را پایین بکشید، دکمه ویرایش (مداد) را بزنید و دکمه SourcVPN را اضافه کنید.")
        }
    }
}
