package com.sourcvpn.app.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sourcvpn.app.data.DirectBypassCatalog
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig

/**
 * Generates clean, valid Xray-core JSON configuration for all native Xray protocols:
 *  - VLESS (REALITY + xtls-rprx-vision + XHTTP/SplitHTTP + WS + gRPC + HTTPUpgrade + TCP-HTTP + mKCP + ECH)
 *  - VMess (AEAD / legacy, all transports + TLS + ECH)
 *  - Trojan (TLS / REALITY, all transports)
 *  - Shadowsocks & Shadowsocks-2022 (plus optional WS/TCP-HTTP/TLS)
 *  - Hysteria2 (native Xray hysteria outbound + QUIC/TLS + Salamander finalmask)
 *  - WireGuard (native Xray wireguard outbound with noKernelTun, reserved, PSK, keepAlive)
 *  - SOCKS5 & HTTP/HTTPS proxy outbounds
 *  - Raw Full Xray JSON outbounds (MASQUE, Finalmask, custom chains, etc.)
 */
object XrayConfigBuilder {

    const val LOCAL_SOCKS_PORT = 10808
    const val LOCAL_HTTP_PORT = 10809
    const val INTERNAL_SOCKS_PORT = 10828
    const val INTERNAL_HTTP_PORT = 10829

    fun internalSocksPort(settings: AppSettings): Int =
        if (settings.lanProxyShareEnabled) INTERNAL_SOCKS_PORT else LOCAL_SOCKS_PORT

    fun internalHttpPort(settings: AppSettings): Int =
        if (settings.lanProxyShareEnabled) INTERNAL_HTTP_PORT else LOCAL_HTTP_PORT

    private val gson = GsonBuilder().setPrettyPrinting().create()

    private val privateLanCidrs = listOf(
        "10.0.0.0/8",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "224.0.0.0/4",
        "::1/128",
        "fc00::/7",
        "fe80::/10"
    )

    fun buildVpnConfig(
        server: ServerConfig,
        settings: AppSettings,
        forceProxyHosts: Collection<String> = emptyList()
    ): String {
        val root = JsonObject()

        root.add("log", JsonObject().apply {
            addProperty("loglevel", "error")
            addProperty("access", "none")
        })

        // Long-session tuned policy (resilient handshakes + stable idle connections)
        root.add("policy", JsonObject().apply {
            add("levels", JsonObject().apply {
                add("8", JsonObject().apply {
                    addProperty("connIdle", 300)
                    addProperty("downlinkOnly", 2)
                    addProperty("handshake", 8)
                    addProperty("uplinkOnly", 2)
                })
            })
        })

        // DNS
        root.add("dns", JsonObject().apply {
            addProperty("queryStrategy", "UseIPv4")
            add("servers", JsonArray().apply {
                add(settings.primaryDns.ifBlank { "1.1.1.1" })
                add(settings.secondaryDns.ifBlank { "8.8.8.8" })
            })
        })

        // Inbounds: Always listen strictly on 127.0.0.1.
        // When LAN Share is enabled, Xray listens on internal loopback ports (10828/10829) while
        // LanShareProxyRelay binds 0.0.0.0:10808/10809 -> 127.0.0.1:10828/10829 to meter LAN clients & usage!
        val socksPort = internalSocksPort(settings)
        val httpPort = internalHttpPort(settings)
        root.add("inbounds", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("tag", "socks")
                addProperty("port", socksPort)
                addProperty("listen", "127.0.0.1")
                addProperty("protocol", "socks")
                add("settings", JsonObject().apply {
                    addProperty("auth", "noauth")
                    addProperty("udp", true)
                    addProperty("userLevel", 8)
                })
                add("sniffing", JsonObject().apply {
                    addProperty("enabled", true)
                    add("destOverride", JsonArray().apply {
                        add("http")
                        add("tls")
                        add("quic")
                    })
                    addProperty("routeOnly", false)
                })
            })
            add(JsonObject().apply {
                addProperty("tag", "http")
                addProperty("port", httpPort)
                addProperty("listen", "127.0.0.1")
                addProperty("protocol", "http")
                add("settings", JsonObject().apply {
                    addProperty("userLevel", 8)
                })
                add("sniffing", JsonObject().apply {
                    addProperty("enabled", true)
                    add("destOverride", JsonArray().apply {
                        add("http")
                        add("tls")
                    })
                })
            })
        })

        val usePlainRelay = needsPlainRelay(server)
        val useFragment = !usePlainRelay && canUseFragment(server, settings)

        // Outbounds: proxy, optional plain-relay/fragment dialer, direct, block
        root.add("outbounds", JsonArray().apply {
            add(buildProxyOutbound(server, settings, useFragment, usePlainRelay))
            if (usePlainRelay) {
                add(buildPlainRelayOutbound(server))
            }
            if (useFragment) {
                add(JsonObject().apply {
                    addProperty("tag", "fragment")
                    addProperty("protocol", "freedom")
                    add("settings", JsonObject().apply {
                        add("fragment", JsonObject().apply {
                            addProperty("packets", "tlshello")
                            addProperty("length", "10-50")
                            addProperty("interval", "10-30")
                        })
                    })
                })
            }
            add(JsonObject().apply {
                addProperty("tag", "direct")
                addProperty("protocol", "freedom")
                add("settings", JsonObject().apply {
                    addProperty("domainStrategy", "UseIP")
                })
            })
            add(JsonObject().apply {
                addProperty("tag", "block")
                addProperty("protocol", "blackhole")
                add("settings", JsonObject().apply {
                    add("response", JsonObject().apply {
                        addProperty("type", "http")
                    })
                })
            })
        })

        // Routing (zero external geoip.dat/geosite.dat dependency)
        root.add("routing", JsonObject().apply {
            addProperty("domainStrategy", "IPIfNonMatch")
            add("rules", JsonArray().apply {
                if (settings.bypassLan) {
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        add("ip", JsonArray().apply {
                            privateLanCidrs.forEach { add(it) }
                        })
                        addProperty("outboundTag", "direct")
                    })
                }
                add(JsonObject().apply {
                    addProperty("type", "field")
                    add("inboundTag", JsonArray().apply { add("http") })
                    addProperty("outboundTag", "proxy")
                })
                val cleanHosts = forceProxyHosts
                    .map { it.trim().lowercase().removePrefix("[").removeSuffix("]") }
                    .filter { it.isNotBlank() && it != "localhost" && it != "127.0.0.1" }
                    .distinct()
                val proxyDomainRules = cleanHosts.filterNot { isIpLiteral(it) }
                val proxyIpRules = cleanHosts.filter { isIpLiteral(it) }
                if (proxyDomainRules.isNotEmpty()) {
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        add("domain", JsonArray().apply {
                            proxyDomainRules.forEach { add("full:$it") }
                        })
                        addProperty("outboundTag", "proxy")
                    })
                }
                if (proxyIpRules.isNotEmpty()) {
                    add(JsonObject().apply {
                        addProperty("type", "field")
                        add("ip", JsonArray().apply {
                            proxyIpRules.forEach { add(it) }
                        })
                        addProperty("outboundTag", "proxy")
                    })
                }
                if (settings.bypassIranDomains) {
                    val resolved = DirectBypassCatalog.resolveXrayRoutingRules(settings)
                    if (resolved.uncheckedIrProxyDomains.isNotEmpty()) {
                        add(JsonObject().apply {
                            addProperty("type", "field")
                            add("domain", JsonArray().apply {
                                resolved.uncheckedIrProxyDomains.forEach { add(it) }
                            })
                            addProperty("outboundTag", "proxy")
                        })
                    }
                    if (resolved.directDomains.isNotEmpty()) {
                        add(JsonObject().apply {
                            addProperty("type", "field")
                            add("domain", JsonArray().apply {
                                resolved.directDomains.forEach { add(it) }
                            })
                            addProperty("outboundTag", "direct")
                        })
                    }
                }
                add(JsonObject().apply {
                    addProperty("type", "field")
                    addProperty("port", "0-65535")
                    addProperty("outboundTag", "proxy")
                })
            })
        })

        return gson.toJson(root)
    }

    /**
     * Minimal Xray JSON for Libv2ray.measureOutboundDelay(config, url).
     */
    fun buildDelayProbeConfig(server: ServerConfig, settings: AppSettings): String {
        val usePlainRelay = needsPlainRelay(server)
        val root = JsonObject()
        root.add("log", JsonObject().apply {
            addProperty("loglevel", "none")
        })
        root.add("outbounds", JsonArray().apply {
            add(
                buildProxyOutbound(
                    server,
                    settings.copy(enableMux = false, enableFragment = false),
                    useFragment = false,
                    usePlainRelay = usePlainRelay
                )
            )
            if (usePlainRelay) {
                add(buildPlainRelayOutbound(server))
            }
        })
        return gson.toJson(root)
    }

    /**
     * Xray-core v26.7.11+ prohibits unencrypted VLESS/Trojan outbounds pointing directly to a public IP/domain.
     * Routing the outbound transport via an internal freedom dialerProxy with redirect preserves exact
     * protocol/WS/HTTP headers while remaining 100% compatible with Xray-core v26.
     */
    internal fun needsPlainRelay(server: ServerConfig): Boolean {
        val sec = server.security.trim().lowercase().ifBlank { "none" }
        if (sec != "none") return false
        if (isPrivateOrLocalAddress(server.address)) return false
        return when (server.protocol) {
            ProtocolType.VLESS -> {
                val enc = server.encryption.trim().lowercase().ifBlank { "none" }
                enc == "none"
            }
            ProtocolType.TROJAN -> true
            else -> false
        }
    }

    private fun buildPlainRelayOutbound(server: ServerConfig): JsonObject {
        val rawAddr = server.address.trim()
        val formattedHost = if (rawAddr.contains(':') && !rawAddr.startsWith("[")) "[$rawAddr]" else rawAddr
        return JsonObject().apply {
            addProperty("tag", "plain-relay")
            addProperty("protocol", "freedom")
            add("settings", JsonObject().apply {
                addProperty("domainStrategy", "UseIP")
                addProperty("redirect", "$formattedHost:${server.port}")
            })
        }
    }

    private fun isPrivateOrLocalAddress(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (host.isBlank() || host == "localhost" || host == "::1" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".internal")) {
            return true
        }
        val parts = host.split('.')
        if (parts.size == 4) {
            val nums = parts.map { it.toIntOrNull() }
            if (nums.all { it != null && it in 0..255 }) {
                val a = nums[0]!!
                val b = nums[1]!!
                if (a == 10 || a == 127) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 169 && b == 254) return true
            }
        }
        return false
    }

    private fun canUseFragment(server: ServerConfig, settings: AppSettings): Boolean {
        if (!settings.enableFragment && !server.enableFragmentOverride) return false
        val sec = server.security.trim().lowercase().ifBlank { "none" }
        if (sec != "tls") return false
        val net = server.network.lowercase()
        if (net == "kcp" || net == "mkcp" || net == "udp" || net == "hysteria") return false
        return server.protocol == ProtocolType.VLESS ||
            server.protocol == ProtocolType.VMESS ||
            server.protocol == ProtocolType.TROJAN ||
            server.protocol == ProtocolType.SHADOWSOCKS
    }

    private fun buildProxyOutbound(
        server: ServerConfig,
        settings: AppSettings,
        useFragment: Boolean,
        usePlainRelay: Boolean = false
    ): JsonObject {
        if (server.protocol == ProtocolType.CUSTOM_JSON && server.rawOutboundJson.isNotBlank()) {
            try {
                val custom = JsonParser.parseString(server.rawOutboundJson).asJsonObject.deepCopy()
                custom.addProperty("tag", "proxy")
                // Strip deprecated allowInsecure from imported legacy JSON so Xray v26 never fails
                custom.getAsJsonObject("streamSettings")
                    ?.getAsJsonObject("tlsSettings")
                    ?.remove("allowInsecure")
                return custom
            } catch (_: Exception) {
            }
        }

        val outbound = JsonObject()
        outbound.addProperty("tag", "proxy")

        val effectiveAddress = if (usePlainRelay) "127.0.0.1" else server.address

        when (server.protocol) {
            ProtocolType.VLESS -> {
                outbound.addProperty("protocol", "vless")
                outbound.add("settings", JsonObject().apply {
                    add("vnext", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", effectiveAddress)
                            addProperty("port", server.port)
                            add("users", JsonArray().apply {
                                add(JsonObject().apply {
                                    addProperty("id", server.uuid)
                                    addProperty("encryption", server.encryption.ifBlank { "none" })
                                    if (server.flow.isNotBlank()) {
                                        addProperty("flow", server.flow)
                                    }
                                    addProperty("level", 8)
                                })
                            })
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(server, useFragment, usePlainRelay))
            }

            ProtocolType.VMESS -> {
                outbound.addProperty("protocol", "vmess")
                outbound.add("settings", JsonObject().apply {
                    add("vnext", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", server.address)
                            addProperty("port", server.port)
                            add("users", JsonArray().apply {
                                add(JsonObject().apply {
                                    addProperty("id", server.uuid)
                                    addProperty("alterId", server.alterId)
                                    addProperty("security", server.encryption.ifBlank { "auto" })
                                    addProperty("level", 8)
                                })
                            })
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(server, useFragment, false))
            }

            ProtocolType.TROJAN -> {
                outbound.addProperty("protocol", "trojan")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", effectiveAddress)
                            addProperty("port", server.port)
                            addProperty("password", server.uuid)
                            addProperty("level", 8)
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(server, useFragment, usePlainRelay))
            }

            ProtocolType.SHADOWSOCKS -> {
                outbound.addProperty("protocol", "shadowsocks")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", server.address)
                            addProperty("port", server.port)
                            addProperty("method", server.shadowsocksMethod.ifBlank { "chacha20-ietf-poly1305" })
                            addProperty("password", server.uuid)
                            addProperty("level", 8)
                        })
                    })
                })
                val needsStream = server.network.lowercase() != "tcp" ||
                    server.security.lowercase() != "none" ||
                    server.headerType.equals("http", ignoreCase = true) ||
                    useFragment
                if (needsStream) {
                    outbound.add("streamSettings", buildStreamSettings(server, useFragment))
                }
            }

            ProtocolType.HYSTERIA2 -> {
                outbound.addProperty("protocol", "hysteria")
                outbound.add("settings", JsonObject().apply {
                    addProperty("version", 2)
                    addProperty("address", server.address)
                    addProperty("port", server.port)
                })
                outbound.add("streamSettings", buildHysteria2StreamSettings(server))
            }

            ProtocolType.WIREGUARD -> {
                outbound.addProperty("protocol", "wireguard")
                outbound.add("settings", buildWireGuardSettings(server))
            }

            ProtocolType.SOCKS -> {
                outbound.addProperty("protocol", "socks")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", server.address)
                            addProperty("port", server.port)
                            if (server.username.isNotBlank() || server.uuid.isNotBlank()) {
                                add("users", JsonArray().apply {
                                    add(JsonObject().apply {
                                        addProperty("user", server.username)
                                        addProperty("pass", server.uuid)
                                        addProperty("level", 8)
                                    })
                                })
                            }
                        })
                    })
                })
            }

            ProtocolType.HTTP -> {
                outbound.addProperty("protocol", "http")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", server.address)
                            addProperty("port", server.port)
                            if (server.username.isNotBlank() || server.uuid.isNotBlank()) {
                                add("users", JsonArray().apply {
                                    add(JsonObject().apply {
                                        addProperty("user", server.username)
                                        addProperty("pass", server.uuid)
                                    })
                                })
                            }
                        })
                    })
                })
                if (server.security.equals("tls", ignoreCase = true)) {
                    outbound.add("streamSettings", buildStreamSettings(server, useFragment = false))
                }
            }

            ProtocolType.CUSTOM_JSON -> {
                outbound.addProperty("protocol", "freedom")
            }
        }

        // Mux only for compatible TCP-based proxy protocols (never with XTLS vision, gRPC, XHTTP, UDP/QUIC protocols)
        val muxSupportedProtocol = server.protocol == ProtocolType.VLESS ||
            server.protocol == ProtocolType.VMESS ||
            server.protocol == ProtocolType.TROJAN ||
            server.protocol == ProtocolType.SHADOWSOCKS
        if (muxSupportedProtocol) {
            val net = server.network.lowercase()
            val canMux = settings.enableMux &&
                server.flow.isBlank() &&
                net != "grpc" &&
                net != "xhttp" &&
                net != "kcp" &&
                net != "mkcp"
            outbound.add("mux", JsonObject().apply {
                addProperty("enabled", canMux)
                addProperty("concurrency", if (canMux) 8 else -1)
            })
        }

        return outbound
    }

    private fun buildHysteria2StreamSettings(server: ServerConfig): JsonObject {
        val stream = JsonObject()
        stream.addProperty("network", "hysteria")
        stream.add("hysteriaSettings", JsonObject().apply {
            addProperty("version", 2)
            addProperty("auth", server.uuid)
            addProperty("udpIdleTimeout", 60)
        })
        stream.addProperty("security", "tls")
        stream.add("tlsSettings", JsonObject().apply {
            addProperty("serverName", server.sni.ifBlank { server.address })
            add("alpn", JsonArray().apply {
                val alpnList = server.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (alpnList.isEmpty()) add("h3") else alpnList.forEach { add(it) }
            })
            if (server.hysteriaPinSha256.isNotBlank()) {
                addProperty("pinnedPeerCertSha256", server.hysteriaPinSha256)
            }
            if (server.echConfigList.isNotBlank()) {
                addProperty("echConfigList", server.echConfigList)
            }
        })
        if (server.hysteriaObfsType.equals("salamander", ignoreCase = true) &&
            server.hysteriaObfsPassword.isNotBlank()
        ) {
            stream.add("finalmask", JsonObject().apply {
                add("udp", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("type", "salamander")
                        add("settings", JsonObject().apply {
                            addProperty("password", server.hysteriaObfsPassword)
                        })
                    })
                })
            })
        }
        return stream
    }

    private fun buildWireGuardSettings(server: ServerConfig): JsonObject {
        val endpointHost = if (server.address.contains(':') && !server.address.startsWith("[")) {
            "[${server.address}]"
        } else {
            server.address
        }
        val localAddresses = server.wireGuardLocalAddress
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("172.16.0.2/32") }

        return JsonObject().apply {
            addProperty("secretKey", server.uuid)
            add("address", JsonArray().apply {
                localAddresses.forEach { add(it) }
            })
            add("peers", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("publicKey", server.wireGuardPublicKey)
                    if (server.wireGuardPreSharedKey.isNotBlank()) {
                        addProperty("preSharedKey", server.wireGuardPreSharedKey)
                    }
                    addProperty("endpoint", "$endpointHost:${server.port}")
                    if (server.wireGuardKeepAlive > 0) {
                        addProperty("keepAlive", server.wireGuardKeepAlive)
                    }
                })
            })
            val reservedNums = server.wireGuardReserved
                .split(",", " ")
                .mapNotNull { it.trim().toIntOrNull() }
                .filter { it in 0..255 }
            if (reservedNums.size == 3) {
                add("reserved", JsonArray().apply {
                    reservedNums.forEach { add(it) }
                })
            }
            addProperty("mtu", if (server.wireGuardMtu in 1200..1500) server.wireGuardMtu else 1420)
            addProperty("noKernelTun", true)
        }
    }

    private fun buildStreamSettings(
        server: ServerConfig,
        useFragment: Boolean,
        usePlainRelay: Boolean = false
    ): JsonObject {
        val stream = JsonObject()
        val net = when (val raw = server.network.lowercase().ifBlank { "tcp" }) {
            "raw" -> "tcp"
            "splithttp" -> "xhttp"
            "mkcp" -> "kcp"
            else -> raw
        }
        val effectiveHost = server.host.trim().ifBlank { if (usePlainRelay) server.address.trim() else "" }
        stream.addProperty("network", net)
        stream.addProperty("security", server.security.lowercase().ifBlank { "none" })

        when (server.security.lowercase()) {
            "tls" -> {
                stream.add("tlsSettings", JsonObject().apply {
                    val serverName = server.sni.ifBlank { server.host.ifBlank { server.address } }
                    addProperty("serverName", serverName)
                    if (server.fingerprint.isNotBlank()) {
                        addProperty("fingerprint", server.fingerprint)
                    }
                    if (server.alpn.isNotBlank()) {
                        add("alpn", JsonArray().apply {
                            server.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                        })
                    }
                    if (server.echConfigList.isNotBlank()) {
                        addProperty("echConfigList", server.echConfigList)
                    }
                })
            }

            "reality" -> {
                stream.add("realitySettings", JsonObject().apply {
                    addProperty("serverName", server.sni.ifBlank { server.host })
                    addProperty("fingerprint", server.fingerprint.ifBlank { "chrome" })
                    addProperty("publicKey", server.realityPublicKey)
                    addProperty("shortId", server.realityShortId)
                    if (server.realitySpiderX.isNotBlank()) {
                        addProperty("spiderX", server.realitySpiderX)
                    }
                    addProperty("show", false)
                })
            }
        }

        when (net) {
            "tcp" -> {
                if (server.headerType.equals("http", ignoreCase = true)) {
                    stream.add("tcpSettings", JsonObject().apply {
                        add("header", JsonObject().apply {
                            addProperty("type", "http")
                            add("request", JsonObject().apply {
                                addProperty("version", "1.1")
                                addProperty("method", "GET")
                                add("path", JsonArray().apply {
                                    add(server.path.ifBlank { "/" })
                                })
                                add("headers", JsonObject().apply {
                                    if (server.host.isNotBlank()) {
                                        add("Host", JsonArray().apply {
                                            server.host.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                                .forEach { add(it) }
                                        })
                                    }
                                    add("User-Agent", JsonArray().apply {
                                        add("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                                    })
                                    add("Accept-Encoding", JsonArray().apply { add("gzip, deflate") })
                                    add("Connection", JsonArray().apply { add("keep-alive") })
                                    addProperty("Pragma", "no-cache")
                                })
                            })
                        })
                    })
                }
            }

            "ws" -> {
                stream.add("wsSettings", JsonObject().apply {
                    addProperty("path", server.path.ifBlank { "/" })
                    if (effectiveHost.isNotBlank()) {
                        addProperty("host", effectiveHost)
                    }
                })
            }

            "httpupgrade" -> {
                stream.add("httpupgradeSettings", JsonObject().apply {
                    addProperty("path", server.path.ifBlank { "/" })
                    if (effectiveHost.isNotBlank()) {
                        addProperty("host", effectiveHost)
                    }
                })
            }

            "xhttp" -> {
                stream.add("xhttpSettings", JsonObject().apply {
                    addProperty("path", server.path.ifBlank { "/" })
                    addProperty("mode", server.xhttpMode.ifBlank { "auto" })
                    if (effectiveHost.isNotBlank()) {
                        addProperty("host", effectiveHost)
                    }
                    if (server.xhttpExtra.isNotBlank()) {
                        try {
                            add("extra", JsonParser.parseString(server.xhttpExtra))
                        } catch (_: Exception) {
                        }
                    }
                })
            }

            "grpc" -> {
                stream.add("grpcSettings", JsonObject().apply {
                    addProperty("serviceName", server.serviceName.ifBlank { server.path.trimStart('/') })
                    addProperty("multiMode", server.grpcMode.equals("multi", ignoreCase = true))
                    if (server.host.isNotBlank()) {
                        addProperty("authority", server.host)
                    }
                })
            }

            "h2", "http" -> {
                stream.add("httpSettings", JsonObject().apply {
                    addProperty("path", server.path.ifBlank { "/" })
                    if (server.host.isNotBlank()) {
                        add("host", JsonArray().apply {
                            server.host.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                        })
                    }
                })
            }

            "kcp" -> {
                stream.add("kcpSettings", JsonObject().apply {
                    add("header", JsonObject().apply {
                        addProperty("type", server.headerType.ifBlank { "none" })
                    })
                    if (server.path.isNotBlank()) {
                        addProperty("seed", server.path)
                    }
                })
            }
        }

        if (server.finalMaskJson.isNotBlank()) {
            try {
                val parsedMask = JsonParser.parseString(server.finalMaskJson)
                if (parsedMask.isJsonObject) {
                    stream.add("finalmask", parsedMask.asJsonObject)
                }
            } catch (_: Exception) {
            }
        }

        // Keep carrier NAT mappings alive on long multi-hour sessions for TCP-based transports
        val isTcpTransport = net != "kcp" && net != "mkcp" && net != "hysteria" && net != "udp"
        if (isTcpTransport || useFragment || usePlainRelay) {
            stream.add("sockopt", JsonObject().apply {
                if (usePlainRelay) {
                    addProperty("dialerProxy", "plain-relay")
                } else if (useFragment) {
                    addProperty("dialerProxy", "fragment")
                }
                if (isTcpTransport) {
                    addProperty("tcpKeepAliveIdle", 45)
                    addProperty("tcpKeepAliveInterval", 30)
                    addProperty("tcpNoDelay", true)
                }
            })
        }

        return stream
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
    }
}
