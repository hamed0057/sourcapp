package com.sourcvpn.app.vpn

import com.sourcvpn.app.core.XrayConfigBuilder
import com.sourcvpn.app.data.model.LanShareRuntimeStats
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.data.model.VpnRuntimeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object VpnStateHolder {

    private val _status = MutableStateFlow(VpnRuntimeStatus())
    val status: StateFlow<VpnRuntimeStatus> = _status.asStateFlow()

    private val _lanShareStats = MutableStateFlow(LanShareRuntimeStats())
    val lanShareStats: StateFlow<LanShareRuntimeStats> = _lanShareStats.asStateFlow()

    @Volatile
    var activeLocalHttpPort: Int = XrayConfigBuilder.LOCAL_HTTP_PORT

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    fun updateStatus(transform: (VpnRuntimeStatus) -> VpnRuntimeStatus) {
        _status.update(transform)
    }

    fun updateLanShareStats(stats: LanShareRuntimeStats) {
        _lanShareStats.value = stats
    }

    fun setDisconnected(errorFa: String? = null) {
        activeLocalHttpPort = XrayConfigBuilder.LOCAL_HTTP_PORT
        _lanShareStats.value = LanShareRuntimeStats(isRelayRunning = false)
        _status.value = VpnRuntimeStatus(
            state = if (errorFa != null) VpnConnectionState.ERROR else VpnConnectionState.DISCONNECTED,
            statusDetailFa = errorFa ?: "اتصال برقرار نیست",
            errorMessageFa = errorFa
        )
    }

    fun appendLog(message: String) {
        val stamp = LocalTime.now().format(timeFormatter)
        val line = "[$stamp] $message"
        _logs.update { current ->
            val updated = current + line
            if (updated.size > 250) updated.takeLast(250) else updated
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun isLocalProxyReady(): Boolean {
        val st = _status.value.state
        return st == VpnConnectionState.CONNECTED_VERIFIED ||
            st == VpnConnectionState.VERIFYING_TRAFFIC ||
            st == VpnConnectionState.CONNECTED_NO_TRAFFIC
    }
}
