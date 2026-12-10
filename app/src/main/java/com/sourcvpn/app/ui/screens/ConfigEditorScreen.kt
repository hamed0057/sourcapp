package com.sourcvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.gson.JsonParser
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan

@Composable
fun ConfigEditorScreen(
    server: ServerConfig,
    onSave: (ServerConfig) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val lang = strings.language
    fun tr(fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }
    var name by remember(server.id) { mutableStateOf(server.name) }
    var address by remember(server.id) { mutableStateOf(server.address) }
    var portText by remember(server.id) { mutableStateOf(server.port.toString()) }
    var uuid by remember(server.id) { mutableStateOf(server.uuid) }
    var username by remember(server.id) { mutableStateOf(server.username) }
    var alterIdText by remember(server.id) { mutableStateOf(server.alterId.toString()) }
    var flow by remember(server.id) { mutableStateOf(server.flow) }
    var encryption by remember(server.id) {
        mutableStateOf(
            server.encryption.ifBlank {
                if (server.protocol == ProtocolType.VMESS) "auto" else "none"
            }
        )
    }
    var shadowsocksMethod by remember(server.id) {
        mutableStateOf(server.shadowsocksMethod.ifBlank { "chacha20-ietf-poly1305" })
    }
    var network by remember(server.id) { mutableStateOf(server.network.lowercase().ifBlank { "tcp" }) }
    var headerType by remember(server.id) { mutableStateOf(server.headerType.lowercase().ifBlank { "none" }) }
    var host by remember(server.id) { mutableStateOf(server.host) }
    var path by remember(server.id) { mutableStateOf(server.path) }
    var serviceName by remember(server.id) { mutableStateOf(server.serviceName) }
    var grpcMode by remember(server.id) { mutableStateOf(server.grpcMode.ifBlank { "gun" }) }
    var xhttpMode by remember(server.id) { mutableStateOf(server.xhttpMode.ifBlank { "auto" }) }
    var xhttpExtra by remember(server.id) { mutableStateOf(server.xhttpExtra) }
    var security by remember(server.id) { mutableStateOf(server.security.lowercase().ifBlank { "none" }) }
    var sni by remember(server.id) { mutableStateOf(server.sni) }
    var fingerprint by remember(server.id) { mutableStateOf(server.fingerprint) }
    var alpn by remember(server.id) { mutableStateOf(server.alpn) }
    var echConfigList by remember(server.id) { mutableStateOf(server.echConfigList) }
    var realityPublicKey by remember(server.id) { mutableStateOf(server.realityPublicKey) }
    var realityShortId by remember(server.id) { mutableStateOf(server.realityShortId) }
    var realitySpiderX by remember(server.id) { mutableStateOf(server.realitySpiderX) }
    var finalMaskJson by remember(server.id) { mutableStateOf(server.finalMaskJson) }
    var enableFragment by remember(server.id) { mutableStateOf(server.enableFragmentOverride) }

    // WireGuard / Hysteria2 / Raw JSON fields
    var wgPublicKey by remember(server.id) { mutableStateOf(server.wireGuardPublicKey) }
    var wgPreSharedKey by remember(server.id) { mutableStateOf(server.wireGuardPreSharedKey) }
    var wgLocalAddress by remember(server.id) { mutableStateOf(server.wireGuardLocalAddress) }
    var wgReserved by remember(server.id) { mutableStateOf(server.wireGuardReserved) }
    var wgMtuText by remember(server.id) { mutableStateOf(server.wireGuardMtu.toString()) }
    var wgKeepAliveText by remember(server.id) { mutableStateOf(server.wireGuardKeepAlive.toString()) }
    var hy2ObfsType by remember(server.id) { mutableStateOf(server.hysteriaObfsType) }
    var hy2ObfsPassword by remember(server.id) { mutableStateOf(server.hysteriaObfsPassword) }
    var hy2PinSha256 by remember(server.id) { mutableStateOf(server.hysteriaPinSha256) }
    var rawOutboundJson by remember(server.id) { mutableStateOf(server.rawOutboundJson) }

    var validationError by remember { mutableStateOf<String?>(null) }

    val supportsTransport = server.protocol in setOf(
        ProtocolType.VLESS,
        ProtocolType.VMESS,
        ProtocolType.TROJAN,
        ProtocolType.SHADOWSOCKS
    )
    val supportsSecurity = supportsTransport || server.protocol == ProtocolType.HTTP

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("ویرایش کانفیگ", "Edit Config", "Редактировать конфиг"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = tr("تنظیمات کامل سرور و پارامترهای Xray", "Full server & Xray parameters", "Полные параметры сервера и Xray"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SkyCyan.copy(alpha = 0.16f)
            ) {
                Text(
                    text = server.protocol.displayName,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = SkyCyan,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Scrollable Form
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. General & Identity Card
            EditorSectionCard(title = tr("مشخصات اصلی سرور", "Server Identity", "Основные параметры")) {
                EditorRtlField(
                    label = tr("ملاحظات (نام نمایشی)", "Remarks (Display Name)", "Название (Remarks)"),
                    value = name,
                    onValueChange = { name = it }
                )

                if (server.protocol == ProtocolType.CUSTOM_JSON) {
                    EditorLtrField(
                        label = tr("ساختار خام Xray Outbound JSON", "Raw Xray Outbound JSON", "Raw Xray Outbound JSON"),
                        value = rawOutboundJson,
                        onValueChange = { rawOutboundJson = it },
                        singleLine = false,
                        minLines = 8,
                        monospace = true
                    )
                } else {
                    EditorLtrField(
                        label = tr("نشانی (Address / Host)", "Address / Host", "Адрес (Address / Host)"),
                        value = address,
                        onValueChange = { address = it }
                    )
                    EditorLtrField(
                        label = tr("پورت (Port)", "Port", "Порт (Port)"),
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                        keyboardType = KeyboardType.Number
                    )

                    when (server.protocol) {
                        ProtocolType.VLESS -> {
                            EditorLtrField(
                                label = "شناسه (UUID)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                            EditorDropdownField(
                                label = "جریان (Flow)",
                                selectedValue = flow,
                                options = listOf(
                                    "" to "--- (بدون جریان)",
                                    "xtls-rprx-vision" to "xtls-rprx-vision",
                                    "xtls-rprx-vision-udp443" to "xtls-rprx-vision-udp443"
                                ),
                                onSelected = { flow = it }
                            )
                            EditorLtrField(
                                label = "رمزنگاری (Encryption)",
                                value = encryption,
                                onValueChange = { encryption = it },
                                placeholder = "none"
                            )
                        }

                        ProtocolType.VMESS -> {
                            EditorLtrField(
                                label = "شناسه (UUID)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                            EditorLtrField(
                                label = "AlterId",
                                value = alterIdText,
                                onValueChange = { alterIdText = it.filter { ch -> ch.isDigit() } },
                                keyboardType = KeyboardType.Number
                            )
                            EditorDropdownField(
                                label = "رمزنگاری (Security)",
                                selectedValue = encryption,
                                options = listOf(
                                    "auto" to "auto",
                                    "aes-128-gcm" to "aes-128-gcm",
                                    "chacha20-poly1305" to "chacha20-poly1305",
                                    "none" to "none",
                                    "zero" to "zero"
                                ),
                                onSelected = { encryption = it }
                            )
                        }

                        ProtocolType.TROJAN -> {
                            EditorLtrField(
                                label = "رمز عبور (Password)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                        }

                        ProtocolType.SHADOWSOCKS -> {
                            EditorLtrField(
                                label = "رمز عبور (Password)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                            EditorDropdownField(
                                label = "روش رمزنگاری (Method)",
                                selectedValue = shadowsocksMethod,
                                options = listOf(
                                    "chacha20-ietf-poly1305" to "chacha20-ietf-poly1305",
                                    "aes-256-gcm" to "aes-256-gcm",
                                    "aes-128-gcm" to "aes-128-gcm",
                                    "2022-blake3-aes-128-gcm" to "2022-blake3-aes-128-gcm",
                                    "2022-blake3-aes-256-gcm" to "2022-blake3-aes-256-gcm",
                                    "2022-blake3-chacha20-poly1305" to "2022-blake3-chacha20-poly1305",
                                    "none" to "none"
                                ),
                                onSelected = { shadowsocksMethod = it }
                            )
                        }

                        ProtocolType.HYSTERIA2 -> {
                            EditorLtrField(
                                label = "رمز احراز هویت (Auth)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                            EditorLtrField(
                                label = "SNI",
                                value = sni,
                                onValueChange = { sni = it }
                            )
                            EditorLtrField(
                                label = "ALPN",
                                value = alpn,
                                onValueChange = { alpn = it },
                                placeholder = "h3"
                            )
                            EditorDropdownField(
                                label = "مبهم‌سازی (Obfs)",
                                selectedValue = hy2ObfsType,
                                options = listOf(
                                    "" to "--- (خاموش)",
                                    "salamander" to "salamander"
                                ),
                                onSelected = { hy2ObfsType = it }
                            )
                            if (hy2ObfsType.equals("salamander", ignoreCase = true)) {
                                EditorLtrField(
                                    label = "رمز Salamander",
                                    value = hy2ObfsPassword,
                                    onValueChange = { hy2ObfsPassword = it }
                                )
                            }
                            EditorLtrField(
                                label = "Pin SHA256 (اختیاری)",
                                value = hy2PinSha256,
                                onValueChange = { hy2PinSha256 = it }
                            )
                        }

                        ProtocolType.WIREGUARD -> {
                            EditorLtrField(
                                label = "کلید خصوصی (Private Key)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                            EditorLtrField(
                                label = "کلید عمومی سرور (Peer Public Key)",
                                value = wgPublicKey,
                                onValueChange = { wgPublicKey = it }
                            )
                            EditorLtrField(
                                label = "Pre-Shared Key (اختیاری)",
                                value = wgPreSharedKey,
                                onValueChange = { wgPreSharedKey = it }
                            )
                            EditorLtrField(
                                label = "آدرس محلی (Local Address)",
                                value = wgLocalAddress,
                                onValueChange = { wgLocalAddress = it },
                                placeholder = "172.16.0.2/32"
                            )
                            EditorLtrField(
                                label = "Reserved (مثلاً 1,2,3)",
                                value = wgReserved,
                                onValueChange = { wgReserved = it }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.weight(1f)) {
                                    EditorLtrField(
                                        label = "MTU",
                                        value = wgMtuText,
                                        onValueChange = { wgMtuText = it.filter { ch -> ch.isDigit() } },
                                        keyboardType = KeyboardType.Number
                                    )
                                }
                                Box(Modifier.weight(1f)) {
                                    EditorLtrField(
                                        label = "KeepAlive (ثانیه)",
                                        value = wgKeepAliveText,
                                        onValueChange = { wgKeepAliveText = it.filter { ch -> ch.isDigit() } },
                                        keyboardType = KeyboardType.Number
                                    )
                                }
                            }
                        }

                        ProtocolType.SOCKS, ProtocolType.HTTP -> {
                            EditorLtrField(
                                label = "نام کاربری (Username)",
                                value = username,
                                onValueChange = { username = it }
                            )
                            EditorLtrField(
                                label = "رمز عبور (Password)",
                                value = uuid,
                                onValueChange = { uuid = it }
                            )
                        }

                        ProtocolType.CUSTOM_JSON -> Unit
                    }
                }
            }

            // 2. Transport Card (Matching V2Box layout: شبکه، نوع head، ws host، ws path، finalMask)
            if (supportsTransport) {
                EditorSectionCard(title = tr("انتقال (Transport)", "Transport", "Транспорт (Transport)")) {
                    EditorDropdownField(
                        label = tr("شبکه (Network)", "Network", "Сеть (Network)"),
                        selectedValue = network,
                        options = listOf(
                            "tcp" to "tcp",
                            "ws" to "ws",
                            "grpc" to "grpc",
                            "httpupgrade" to "httpupgrade",
                            "xhttp" to "xhttp",
                            "h2" to "h2",
                            "kcp" to "kcp"
                        ),
                        onSelected = { network = it }
                    )

                    if (network == "tcp" || network == "kcp") {
                        EditorDropdownField(
                            label = "نوع header",
                            selectedValue = headerType,
                            options = if (network == "tcp") {
                                listOf("none" to "---", "http" to "http")
                            } else {
                                listOf(
                                    "none" to "---",
                                    "srtp" to "srtp",
                                    "utp" to "utp",
                                    "wechat-video" to "wechat-video",
                                    "dtls" to "dtls",
                                    "wireguard" to "wireguard"
                                )
                            },
                            onSelected = { headerType = it }
                        )
                    }

                    if (network != "kcp") {
                        val hostLabel = when (network) {
                            "ws" -> "ws host"
                            "xhttp" -> "xhttp host"
                            "httpupgrade" -> "httpupgrade host"
                            "grpc" -> "gRPC authority"
                            else -> "Host"
                        }
                        EditorLtrField(
                            label = hostLabel,
                            value = host,
                            onValueChange = { host = it }
                        )
                    }

                    when (network) {
                        "grpc" -> {
                            EditorLtrField(
                                label = "Service Name",
                                value = serviceName,
                                onValueChange = { serviceName = it }
                            )
                            EditorDropdownField(
                                label = "حالت gRPC",
                                selectedValue = grpcMode,
                                options = listOf("gun" to "gun", "multi" to "multi"),
                                onSelected = { grpcMode = it }
                            )
                        }

                        "xhttp" -> {
                            EditorLtrField(
                                label = "xhttp path",
                                value = path,
                                onValueChange = { path = it },
                                placeholder = "/"
                            )
                            EditorDropdownField(
                                label = "xhttp mode",
                                selectedValue = xhttpMode,
                                options = listOf(
                                    "auto" to "auto",
                                    "packet-up" to "packet-up",
                                    "stream-up" to "stream-up",
                                    "stream-one" to "stream-one"
                                ),
                                onSelected = { xhttpMode = it }
                            )
                            EditorLtrField(
                                label = "xhttp extra JSON (اختیاری)",
                                value = xhttpExtra,
                                onValueChange = { xhttpExtra = it },
                                singleLine = false,
                                minLines = 2,
                                monospace = true
                            )
                        }

                        else -> {
                            val pathLabel = when (network) {
                                "ws" -> "ws path"
                                "kcp" -> "mKCP seed"
                                else -> "Path"
                            }
                            EditorLtrField(
                                label = pathLabel,
                                value = path,
                                onValueChange = { path = it },
                                placeholder = if (network == "kcp") "" else "/"
                            )
                        }
                    }

                    EditorLtrField(
                        label = "finalMask raw JSON (اختیاری · { FinalMaskObject })",
                        value = finalMaskJson,
                        onValueChange = { finalMaskJson = it },
                        singleLine = false,
                        minLines = 2,
                        monospace = true
                    )
                }
            }

            // 3. Security / TLS / REALITY + Fragment Card
            if (supportsSecurity) {
                EditorSectionCard(title = tr("امنیت و TLS", "Security & TLS", "Безопасность и TLS")) {
                    EditorDropdownField(
                        label = tr("TLS / امنیت", "TLS / Security", "TLS / Безопасность"),
                        selectedValue = security,
                        options = if (server.protocol == ProtocolType.HTTP) {
                            listOf("none" to "--- (خاموش)", "tls" to "tls")
                        } else {
                            listOf(
                                "none" to "--- (خاموش)",
                                "tls" to "tls",
                                "reality" to "reality"
                            )
                        },
                        onSelected = { security = it }
                    )

                    if (security == "tls" || security == "reality") {
                        EditorLtrField(
                            label = "SNI (Server Name)",
                            value = sni,
                            onValueChange = { sni = it }
                        )
                        EditorDropdownField(
                            label = "Fingerprint (uTLS)",
                            selectedValue = fingerprint,
                            options = listOf(
                                "" to "---",
                                "chrome" to "chrome",
                                "firefox" to "firefox",
                                "safari" to "safari",
                                "ios" to "ios",
                                "android" to "android",
                                "edge" to "edge",
                                "random" to "random",
                                "randomized" to "randomized"
                            ),
                            onSelected = { fingerprint = it }
                        )
                    }

                    if (security == "tls") {
                        EditorLtrField(
                            label = "ALPN (مثلاً h2,http/1.1)",
                            value = alpn,
                            onValueChange = { alpn = it }
                        )
                        EditorLtrField(
                            label = "ECH Config List (اختیاری)",
                            value = echConfigList,
                            onValueChange = { echConfigList = it }
                        )
                    }

                    if (security == "reality") {
                        EditorLtrField(
                            label = "Public Key (pbk)",
                            value = realityPublicKey,
                            onValueChange = { realityPublicKey = it }
                        )
                        EditorLtrField(
                            label = "Short ID (sid)",
                            value = realityShortId,
                            onValueChange = { realityShortId = it }
                        )
                        EditorLtrField(
                            label = "SpiderX (spx)",
                            value = realitySpiderX,
                            onValueChange = { realitySpiderX = it },
                            placeholder = "/"
                        )
                    }

                    if (supportsTransport) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Fragment",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("تکه‌تکه کردن بسته اولیه TLS برای همین کانفیگ", "Split initial TLS packet for this config", "Фрагментация начального пакета TLS"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = enableFragment,
                                onCheckedChange = { enableFragment = it }
                            )
                        }
                    }
                }
            }

            if (validationError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralError.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CoralError.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // Sticky Save Button
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (server.protocol == ProtocolType.CUSTOM_JSON) {
                    val trimmedJson = rawOutboundJson.trim()
                    val okJson = try {
                        JsonParser.parseString(trimmedJson).isJsonObject
                    } catch (_: Exception) {
                        false
                    }
                    if (!okJson) {
                        validationError = tr("ساختار JSON واردشده معتبر نیست.", "Invalid JSON object.", "Некорректная структура JSON.")
                        return@Button
                    }
                    validationError = null
                    onSave(
                        server.copy(
                            name = name.trim().ifBlank { server.name },
                            rawOutboundJson = trimmedJson,
                            rawUri = trimmedJson
                        )
                    )
                    return@Button
                }

                val cleanAddr = address.trim()
                val parsedPort = portText.trim().toIntOrNull()
                if (cleanAddr.isBlank()) {
                    validationError = tr("نشانی سرور (Address) نمی‌تواند خالی باشد.", "Server address cannot be empty.", "Адрес сервера не может быть пустым.")
                    return@Button
                }
                if (parsedPort == null || parsedPort !in 1..65535) {
                    validationError = tr("پورت باید عددی بین ۱ تا ۶۵۵۳۵ باشد.", "Port must be between 1 and 65535.", "Порт должен быть от 1 до 65535.")
                    return@Button
                }
                val cleanMask = finalMaskJson.trim()
                if (cleanMask.isNotEmpty()) {
                    val validMask = try {
                        JsonParser.parseString(cleanMask).isJsonObject
                    } catch (_: Exception) {
                        false
                    }
                    if (!validMask) {
                        validationError = tr("فرمت finalMask باید یک شیء JSON معتبر (با { ... }) باشد.", "finalMask must be a valid JSON object ({ ... }).", "finalMask должен быть JSON-объектом ({ ... }).")
                        return@Button
                    }
                }

                validationError = null
                onSave(
                    server.copy(
                        name = name.trim().ifBlank { "$cleanAddr:$parsedPort" },
                        address = cleanAddr,
                        port = parsedPort,
                        uuid = uuid.trim(),
                        username = username.trim(),
                        alterId = alterIdText.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        flow = flow.trim(),
                        encryption = encryption.trim().ifBlank {
                            if (server.protocol == ProtocolType.VMESS) "auto" else "none"
                        },
                        shadowsocksMethod = shadowsocksMethod.trim(),
                        network = network.trim().lowercase().ifBlank { "tcp" },
                        headerType = headerType.trim().lowercase().ifBlank { "none" },
                        host = host.trim(),
                        path = path.trim(),
                        serviceName = serviceName.trim(),
                        grpcMode = grpcMode.trim().ifBlank { "gun" },
                        xhttpMode = xhttpMode.trim().ifBlank { "auto" },
                        xhttpExtra = xhttpExtra.trim(),
                        security = security.trim().lowercase().ifBlank { "none" },
                        sni = sni.trim(),
                        fingerprint = fingerprint.trim(),
                        alpn = alpn.trim(),
                        echConfigList = echConfigList.trim(),
                        realityPublicKey = realityPublicKey.trim(),
                        realityShortId = realityShortId.trim(),
                        realitySpiderX = realitySpiderX.trim(),
                        finalMaskJson = cleanMask,
                        enableFragmentOverride = enableFragment,
                        wireGuardPublicKey = wgPublicKey.trim(),
                        wireGuardPreSharedKey = wgPreSharedKey.trim(),
                        wireGuardLocalAddress = wgLocalAddress.trim(),
                        wireGuardReserved = wgReserved.trim(),
                        wireGuardMtu = wgMtuText.trim().toIntOrNull()?.coerceIn(1200, 1500) ?: 1420,
                        wireGuardKeepAlive = wgKeepAliveText.trim().toIntOrNull()?.coerceAtLeast(0) ?: 25,
                        hysteriaObfsType = hy2ObfsType.trim(),
                        hysteriaObfsPassword = hy2ObfsPassword.trim(),
                        hysteriaPinSha256 = hy2PinSha256.trim()
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MintEmerald,
                contentColor = Color(0xFF04221B)
            )
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = tr("ذخیره تغییرات کانفیگ", "Save Config Changes", "Сохранить изменения"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun EditorSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MintEmerald
            )
            content()
        }
    }
}

@Composable
private fun EditorRtlField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun EditorLtrField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    monospace: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Ascii
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = if (singleLine) 1 else 10,
                placeholder = if (placeholder.isNotEmpty()) {
                    { Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)) }
                } else null,
                textStyle = if (monospace) {
                    MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun EditorDropdownField(
    label: String,
    selectedValue: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val displayLabel = options.firstOrNull { it.first.equals(selectedValue, ignoreCase = true) }?.second
        ?: selectedValue.ifBlank { "---" }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedCard(
                onClick = { expanded = true },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = displayLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = SkyCyan
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { (value, title) ->
                    DropdownMenuItem(
                        text = { Text(title) },
                        onClick = {
                            expanded = false
                            onSelected(value)
                        }
                    )
                }
            }
        }
    }
}
