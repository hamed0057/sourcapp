package com.sourcvpn.app.util

import java.net.Inet4Address
import java.net.NetworkInterface

enum class LanInterfaceKind {
    HOTSPOT,
    WIFI,
    OTHER
}

data class DetectedLanAddress(
    val ip: String,
    val interfaceName: String,
    val kind: LanInterfaceKind
)

/**
 * Discovers active local Hotspot and Wi-Fi IPv4 addresses using standard java.net.NetworkInterface.
 * Requires ZERO extra permissions (100% Google Play compliant — no location or Wi-Fi permissions).
 */
object LanIpDetector {

    fun detectLocalAddresses(): List<DetectedLanAddress> {
        val found = mutableListOf<DetectedLanAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement() ?: continue
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.orEmpty().lowercase()
                if (name.startsWith("tun") || name.startsWith("vpn") || name.startsWith("ppp") ||
                    name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("dummy") ||
                    name.startsWith("lo")
                ) {
                    continue
                }

                val addrs = iface.inetAddresses ?: continue
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                    val ip = addr.hostAddress?.trim().orEmpty()
                    if (ip.isBlank() || ip.startsWith("10.10.14.") || ip.startsWith("10.10.10.") || ip.startsWith("172.19.0.")) continue // skip VPN TUN subnets
                    if (!isPrivateIpv4(ip)) continue

                    val kind = classifyInterface(name, ip)
                    found.add(DetectedLanAddress(ip = ip, interfaceName = iface.name.orEmpty(), kind = kind))
                }
            }
        } catch (_: Throwable) {
        }

        // Prioritize Hotspot first (most common for phone-to-phone VPN sharing), then Wi-Fi, then other
        return found
            .distinctBy { it.ip }
            .sortedBy {
                when (it.kind) {
                    LanInterfaceKind.HOTSPOT -> 0
                    LanInterfaceKind.WIFI -> 1
                    LanInterfaceKind.OTHER -> 2
                }
            }
    }

    private fun classifyInterface(lowerName: String, ip: String): LanInterfaceKind {
        val isHotspotName = lowerName.startsWith("ap") ||
            lowerName.startsWith("swlan") ||
            lowerName.contains("softap") ||
            lowerName.contains("wlan1") ||
            lowerName.contains("wlan2") ||
            lowerName.contains("rndis") ||
            lowerName.contains("tether")
        val isHotspotSubnet = ip.startsWith("192.168.43.") ||
            ip.startsWith("192.168.49.") ||
            ip.startsWith("192.168.137.") ||
            ip.startsWith("10.42.0.") ||
            ip.endsWith(".1") && lowerName.startsWith("wlan") && !ip.startsWith("192.168.1.")
        if (isHotspotName || isHotspotSubnet) return LanInterfaceKind.HOTSPOT
        if (lowerName.startsWith("wlan") || lowerName.startsWith("wifi") || lowerName.startsWith("eth")) {
            return LanInterfaceKind.WIFI
        }
        return LanInterfaceKind.OTHER
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }
}
