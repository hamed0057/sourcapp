package com.sourcvpn.app.core

import com.google.gson.JsonObject
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Serializes any ServerConfig (including locally edited configs) into a standard,
 * cross-client compatible URI (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard, SOCKS, HTTP, JSON)
 * for QR code generation and link copying.
 */
object ConfigSerializer {

    fun serialize(server: ServerConfig): String {
        return when (server.protocol) {
            ProtocolType.VLESS -> serializeVless(server)
            ProtocolType.VMESS -> serializeVmess(server)
            ProtocolType.TROJAN -> serializeTrojan(server)
            ProtocolType.SHADOWSOCKS -> serializeShadowsocks(server)
            ProtocolType.HYSTERIA2 -> serializeHysteria2(server)
            ProtocolType.WIREGUARD -> serializeWireGuard(server)
            ProtocolType.SOCKS -> serializeSocks(server)
            ProtocolType.HTTP -> serializeHttp(server)
            ProtocolType.CUSTOM_JSON -> server.rawOutboundJson.ifBlank { server.rawUri }
        }
    }

    private fun enc(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    private fun fmtHost(address: String): String {
        val a = address.trim()
        return if (a.contains(':') && !a.startsWith("[")) "[$a]" else a
    }

    private fun buildQuery(params: List<Pair<String, String>>): String {
        return params
            .filter { it.second.isNotBlank() }
            .joinToString("&") { (k, v) -> "$k=${enc(v)}" }
    }

    private fun serializeVless(s: ServerConfig): String {
        val net = s.network.trim().lowercase().ifBlank { "tcp" }
        val sec = s.security.trim().lowercase().ifBlank { "none" }
        val params = mutableListOf(
            "encryption" to s.encryption.trim().ifBlank { "none" },
            "security" to sec,
            "type" to net
        )
        if (s.flow.isNotBlank()) params += "flow" to s.flow.trim()
        if (s.headerType.isNotBlank() && !s.headerType.equals("none", ignoreCase = true)) {
            params += "headerType" to s.headerType.trim()
        }
        if (s.host.isNotBlank()) params += "host" to s.host.trim()
        when (net) {
            "grpc" -> {
                val svc = s.serviceName.ifBlank { s.path.trimStart('/') }
                if (svc.isNotBlank()) params += "serviceName" to svc
                if (s.grpcMode.isNotBlank()) params += "mode" to s.grpcMode.trim()
            }
            "xhttp", "splithttp" -> {
                if (s.path.isNotBlank()) params += "path" to s.path.trim()
                if (s.xhttpMode.isNotBlank()) params += "mode" to s.xhttpMode.trim()
                if (s.xhttpExtra.isNotBlank()) params += "extra" to s.xhttpExtra.trim()
            }
            "kcp", "mkcp" -> {
                if (s.path.isNotBlank()) params += "seed" to s.path.trim()
            }
            else -> {
                if (s.path.isNotBlank()) params += "path" to s.path.trim()
            }
        }
        if (sec == "tls" || sec == "reality") {
            if (s.sni.isNotBlank()) params += "sni" to s.sni.trim()
            if (s.fingerprint.isNotBlank()) params += "fp" to s.fingerprint.trim()
        }
        if (sec == "tls") {
            if (s.alpn.isNotBlank()) params += "alpn" to s.alpn.trim()
            if (s.echConfigList.isNotBlank()) params += "ech" to s.echConfigList.trim()
        }
        if (sec == "reality") {
            if (s.realityPublicKey.isNotBlank()) params += "pbk" to s.realityPublicKey.trim()
            if (s.realityShortId.isNotBlank()) params += "sid" to s.realityShortId.trim()
            if (s.realitySpiderX.isNotBlank()) params += "spx" to s.realitySpiderX.trim()
        }
        val query = buildQuery(params)
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "vless://${enc(s.uuid.trim())}@${fmtHost(s.address)}:${s.port}?$query$remark"
    }

    private fun serializeVmess(s: ServerConfig): String {
        val net = s.network.trim().lowercase().ifBlank { "tcp" }
        val sec = s.security.trim().lowercase().ifBlank { "none" }
        val obj = JsonObject().apply {
            addProperty("v", "2")
            addProperty("ps", s.name.trim())
            addProperty("add", s.address.trim())
            addProperty("port", s.port.toString())
            addProperty("id", s.uuid.trim())
            addProperty("aid", s.alterId.toString())
            addProperty("scy", s.encryption.trim().ifBlank { "auto" })
            addProperty("net", net)
            addProperty("type", s.headerType.trim().ifBlank { "none" })
            addProperty("host", s.host.trim())
            addProperty("path", if (net == "grpc") s.serviceName.ifBlank { s.path } else s.path.trim())
            addProperty("tls", if (sec == "tls") "tls" else "")
            addProperty("sni", s.sni.trim())
            addProperty("alpn", s.alpn.trim())
            addProperty("fp", s.fingerprint.trim())
            if (s.echConfigList.isNotBlank()) addProperty("ech", s.echConfigList.trim())
            if (s.xhttpExtra.isNotBlank()) addProperty("extra", s.xhttpExtra.trim())
        }
        val b64 = Base64.getEncoder().encodeToString(obj.toString().toByteArray(StandardCharsets.UTF_8))
        return "vmess://$b64"
    }

    private fun serializeTrojan(s: ServerConfig): String {
        val net = s.network.trim().lowercase().ifBlank { "tcp" }
        val sec = s.security.trim().lowercase().ifBlank { "tls" }
        val params = mutableListOf(
            "security" to sec,
            "type" to net
        )
        if (s.headerType.isNotBlank() && !s.headerType.equals("none", ignoreCase = true)) {
            params += "headerType" to s.headerType.trim()
        }
        if (s.host.isNotBlank()) params += "host" to s.host.trim()
        if (net == "grpc") {
            val svc = s.serviceName.ifBlank { s.path.trimStart('/') }
            if (svc.isNotBlank()) params += "serviceName" to svc
            if (s.grpcMode.isNotBlank()) params += "mode" to s.grpcMode.trim()
        } else if (s.path.isNotBlank()) {
            params += "path" to s.path.trim()
        }
        if (sec == "tls" || sec == "reality") {
            if (s.sni.isNotBlank()) params += "sni" to s.sni.trim()
            if (s.fingerprint.isNotBlank()) params += "fp" to s.fingerprint.trim()
        }
        if (sec == "tls") {
            if (s.alpn.isNotBlank()) params += "alpn" to s.alpn.trim()
            if (s.echConfigList.isNotBlank()) params += "ech" to s.echConfigList.trim()
        }
        if (sec == "reality") {
            if (s.realityPublicKey.isNotBlank()) params += "pbk" to s.realityPublicKey.trim()
            if (s.realityShortId.isNotBlank()) params += "sid" to s.realityShortId.trim()
            if (s.realitySpiderX.isNotBlank()) params += "spx" to s.realitySpiderX.trim()
        }
        val query = buildQuery(params)
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "trojan://${enc(s.uuid.trim())}@${fmtHost(s.address)}:${s.port}?$query$remark"
    }

    private fun serializeShadowsocks(s: ServerConfig): String {
        val method = s.shadowsocksMethod.trim().ifBlank { "chacha20-ietf-poly1305" }
        val userInfo = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("$method:${s.uuid.trim()}".toByteArray(StandardCharsets.UTF_8))
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "ss://$userInfo@${fmtHost(s.address)}:${s.port}$remark"
    }

    private fun serializeHysteria2(s: ServerConfig): String {
        val params = mutableListOf<Pair<String, String>>()
        if (s.sni.isNotBlank()) params += "sni" to s.sni.trim()
        if (s.alpn.isNotBlank()) params += "alpn" to s.alpn.trim()
        if (s.hysteriaObfsType.isNotBlank()) {
            params += "obfs" to s.hysteriaObfsType.trim()
            if (s.hysteriaObfsPassword.isNotBlank()) params += "obfs-password" to s.hysteriaObfsPassword.trim()
        }
        if (s.hysteriaPinSha256.isNotBlank()) params += "pinSHA256" to s.hysteriaPinSha256.trim()
        val query = buildQuery(params)
        val qPart = if (query.isNotEmpty()) "/?$query" else "/"
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "hysteria2://${enc(s.uuid.trim())}@${fmtHost(s.address)}:${s.port}$qPart$remark"
    }

    private fun serializeWireGuard(s: ServerConfig): String {
        val params = mutableListOf<Pair<String, String>>()
        if (s.wireGuardPublicKey.isNotBlank()) params += "publickey" to s.wireGuardPublicKey.trim()
        if (s.wireGuardPreSharedKey.isNotBlank()) params += "presharedkey" to s.wireGuardPreSharedKey.trim()
        if (s.wireGuardLocalAddress.isNotBlank()) params += "address" to s.wireGuardLocalAddress.trim()
        if (s.wireGuardReserved.isNotBlank()) params += "reserved" to s.wireGuardReserved.trim()
        if (s.wireGuardMtu in 1200..1500) params += "mtu" to s.wireGuardMtu.toString()
        val query = buildQuery(params)
        val qPart = if (query.isNotEmpty()) "/?$query" else "/"
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "wireguard://${enc(s.uuid.trim())}@${fmtHost(s.address)}:${s.port}$qPart$remark"
    }

    private fun serializeSocks(s: ServerConfig): String {
        val auth = if (s.username.isNotBlank() || s.uuid.isNotBlank()) {
            "${enc(s.username.trim())}:${enc(s.uuid.trim())}@"
        } else ""
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "socks5://$auth${fmtHost(s.address)}:${s.port}$remark"
    }

    private fun serializeHttp(s: ServerConfig): String {
        val scheme = if (s.security.equals("tls", ignoreCase = true)) "https-proxy" else "http-proxy"
        val auth = if (s.username.isNotBlank() || s.uuid.isNotBlank()) {
            "${enc(s.username.trim())}:${enc(s.uuid.trim())}@"
        } else ""
        val remark = if (s.name.isNotBlank()) "#${enc(s.name.trim())}" else ""
        return "$scheme://$auth${fmtHost(s.address)}:${s.port}$remark"
    }
}
