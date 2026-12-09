package com.sourcvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.BuildConfig
import com.sourcvpn.app.R
import com.sourcvpn.app.data.DirectBypassCatalog
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.ThemeMode
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.PurpleAccent
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.util.ApnSettingsLauncher
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.SourcQuickSettingsTileService
import libv2ray.Libv2ray

@Composable
fun SettingsScreen(
    settings: AppSettings,
    logs: List<String>,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    onOpenApnGuide: () -> Unit,
    onOpenPerAppVpn: () -> Unit,
    onOpenDirectDomains: () -> Unit,
    onClearLogs: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    var showDnsDialog by remember { mutableStateOf(false) }
    var showAdvancedCoreDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showWidgetPickerDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val ignoringBatteryOpt = remember { ApnSettingsLauncher.isIgnoringBatteryOptimizations(context) }

    val xrayVersion = remember {
        try {
            Libv2ray.checkVersionX()
        } catch (_: Throwable) {
            "Xray-core"
        }
    }

    val directPresetsActive = DirectBypassCatalog.enabledPresetCount(settings)
    val directCustomActive = settings.customDirectDomains.orEmpty().size
    val advancedSummary = buildString {
        append("Fragment: ")
        append(if (settings.enableFragment) "روشن" else "خاموش")
        append("  ·  Mux: ")
        append(if (settings.enableMux) "روشن" else "خاموش")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "تنظیمات",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Section 1: Connection & Traffic Routing
        SettingsSectionCard(title = "اتصال و مسیریابی") {
            SettingsNavRow(
                icon = Icons.Rounded.Apps,
                iconTint = PurpleAccent,
                title = "انتخاب برنامه‌ها (Per-App VPN)",
                subtitle = if (settings.perAppVpnEnabled && settings.selectedAppPackages.isNotEmpty()) {
                    val mode = if (settings.perAppOnlySelectedUseVpn) "فقط برنامه‌های انتخابی" else "به‌جز برنامه‌های انتخابی"
                    "فعال · $mode (${JalaliCalendar.toPersianDigits(settings.selectedAppPackages.size)} برنامه)"
                } else {
                    "تعیین برنامه‌هایی که از تونل VPN عبور کنند"
                },
                onClick = onOpenPerAppVpn
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchNavRow(
                icon = Icons.Rounded.Language,
                iconTint = MintEmerald,
                title = "عبور مستقیم سایت‌ها و بانک‌ها",
                subtitle = if (settings.bypassIranDomains) {
                    val customPart = if (directCustomActive > 0) " و ${JalaliCalendar.toPersianDigits(directCustomActive)} سایت شخصی" else ""
                    "${JalaliCalendar.toPersianDigits(directPresetsActive)} مورد معروف$customPart · برای مدیریت ضربه بزنید"
                } else {
                    "غیرفعال · برای انتخاب و افزودن سایت ضربه بزنید"
                },
                checked = settings.bypassIranDomains,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(bypassIranDomains = enabled) }
                },
                onRowClick = onOpenDirectDomains
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchRow(
                icon = Icons.Rounded.Router,
                iconTint = SkyCyan,
                title = "عبور مستقیم شبکه محلی (LAN)",
                subtitle = "دسترسی مستقیم به مودم و دستگاه‌های شبکه داخلی",
                checked = settings.bypassLan,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(bypassLan = enabled) }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsSwitchRow(
                icon = Icons.Rounded.Lock,
                iconTint = SkyCyan,
                title = "حفظ IP ثابت (موقعیت کشور و شهر)",
                subtitle = "پیش‌فرض خاموش؛ در صورت روشن بودن، هنگام قطعی به همان سرور متصل می‌شود",
                checked = settings.staticIpAutoReconnect,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(staticIpAutoReconnect = enabled) }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.ToggleOn,
                iconTint = MintEmerald,
                title = "افزودن دکمه به نوار وضعیت گوشی",
                subtitle = "قطع و وصل سریع SourcVPN از منوی بالای گوشی (Quick Settings)",
                onClick = {
                    SourcQuickSettingsTileService.requestPinQuickSettingsTile(context, onShowMessage)
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Widgets,
                iconTint = SkyCyan,
                title = "افزودن ویجت به صفحه اصلی گوشی (۴ مدل)",
                subtitle = "انتخاب از بین نوار کلاسیک، دکمه دایره‌ای، داشبورد کامل و کپسول شیشه‌ای",
                onClick = { showWidgetPickerDialog = true }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Dns,
                iconTint = MintEmerald,
                title = "تنظیمات DNS",
                subtitle = "${settings.primaryDns}  /  ${settings.secondaryDns}",
                onClick = { showDnsDialog = true }
            )
        }

        // Section 2: Subscriptions & Core Engine
        SettingsSectionCard(title = "اشتراک و هسته Xray") {
            SettingsSwitchRow(
                icon = Icons.Rounded.Sync,
                iconTint = MintEmerald,
                title = "به‌روزرسانی خودکار اشتراک‌ها",
                subtitle = "در صورت خطا، سرورهای قبلی شما کاملاً حفظ می‌شوند",
                checked = settings.autoUpdateEnabled,
                onCheckedChange = { enabled ->
                    onUpdateSettings { it.copy(autoUpdateEnabled = enabled) }
                }
            )
            if (settings.autoUpdateEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "بازه به‌روزرسانی:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    listOf(6, 12, 24).forEach { hours ->
                        FilterChip(
                            selected = settings.autoUpdateIntervalHours == hours,
                            onClick = { onUpdateSettings { it.copy(autoUpdateIntervalHours = hours) } },
                            label = {
                                Text(
                                    text = "${JalaliCalendar.toPersianDigits(hours)} ساعت",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Tune,
                iconTint = AmberWarn,
                title = "تنظیمات پیشرفته هسته (Fragment / Mux)",
                subtitle = advancedSummary,
                onClick = { showAdvancedCoreDialog = true }
            )
        }

        // Section 3: Tools & Diagnostics (moved cleanly off Home Screen)
        SettingsSectionCard(title = "ابزارها و عیب‌یابی") {
            SettingsNavRow(
                icon = Icons.Rounded.Speed,
                iconTint = SkyCyan,
                title = "تست سرعت (Speed Test)",
                subtitle = "اندازه‌گیری پینگ، جیتر، سرعت دانلود و آپلود",
                onClick = onOpenSpeedTest
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                iconTint = AmberWarn,
                title = "چرا وصل نمی‌شم؟ (عیب‌یابی)",
                subtitle = "بررسی گام‌به‌گام اینترنت، دسترسی سرور و عبور ترافیک",
                onClick = onOpenDiagnostics
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.SimCard,
                iconTint = MintEmerald,
                title = "آموزش تنظیم APN موبایل",
                subtitle = "راهنمای تنظیمات شبکه برای سامسونگ، شیائومی و اپراتورها",
                onClick = onOpenApnGuide
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.Terminal,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                title = "گزارش فنی هسته (Logs)",
                subtitle = "مشاهده و پاک‌سازی لاگ‌های اتصال Xray",
                onClick = { showLogsDialog = true }
            )
        }

        // Section 4: Appearance, Battery & Privacy
        SettingsSectionCard(title = "ظاهر، باتری و حریم خصوصی") {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, null, tint = PurpleAccent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("تم برنامه", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(mode.labelFa, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.BatterySaver,
                iconTint = MintEmerald,
                title = "بهینه‌سازی باتری و پایداری پس‌زمینه",
                subtitle = if (ignoringBatteryOpt) {
                    "مصرف بهینه و پایداری پس‌زمینه فعال است"
                } else {
                    "برای جلوگیری از قطع شدن در پس‌زمینه ضربه بزنید"
                },
                onClick = { ApnSettingsLauncher.openBatteryOptimizationSettings(context) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsNavRow(
                icon = Icons.Rounded.PrivacyTip,
                iconTint = SkyCyan,
                title = "حریم خصوصی و نحوه عملکرد VPN",
                subtitle = "سیاست عدم ثبت لاگ (No-Logs) و اطلاعات نسخه برنامه",
                onClick = { showPrivacyDialog = true }
            )
            if (BuildConfig.ENABLE_GITHUB_UPDATER) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsNavRow(
                    icon = Icons.Rounded.SystemUpdate,
                    iconTint = MintEmerald,
                    title = "بررسی نسخه جدید (گیت‌هاب)",
                    subtitle = "بررسی انتشار نسخه جدید SourcVPN در GitHub Releases",
                    onClick = onCheckForUpdates
                )
            }
        }

        // Compact App Footer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.sourcvpn_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "SourcVPN ${BuildConfig.VERSION_NAME}  ·  $xrayVersion",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showWidgetPickerDialog) {
        AlertDialog(
            onDismissRequest = { showWidgetPickerDialog = false },
            title = { Text("انتخاب سبک ویجت صفحه اصلی") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "یکی از ۴ مدل ویجت SourcVPN را انتخاب کنید تا روی صفحه اصلی گوشی اضافه شود:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    com.sourcvpn.app.widget.SourcWidgetStyle.entries.forEach { style ->
                        Card(
                            onClick = {
                                showWidgetPickerDialog = false
                                com.sourcvpn.app.widget.SourcWidgetHelper.requestPinWidgetStyle(
                                    context = context,
                                    style = style,
                                    onMessage = onShowMessage
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = style.titleFa,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(SkyCyan.copy(alpha = 0.16f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = style.sizeBadge,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SkyCyan
                                        )
                                    }
                                }
                                Text(
                                    text = style.subtitleFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWidgetPickerDialog = false }) { Text("بستن") }
            }
        )
    }

    if (showDnsDialog) {
        var primary by remember { mutableStateOf(settings.primaryDns) }
        var secondary by remember { mutableStateOf(settings.secondaryDns) }
        AlertDialog(
            onDismissRequest = { showDnsDialog = false },
            title = { Text("تنظیمات DNS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = primary == "1.1.1.1",
                            onClick = { primary = "1.1.1.1"; secondary = "1.0.0.1" },
                            label = { Text("Cloudflare", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = primary == "8.8.8.8",
                            onClick = { primary = "8.8.8.8"; secondary = "8.8.4.4" },
                            label = { Text("Google", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = primary == "9.9.9.9",
                            onClick = { primary = "9.9.9.9"; secondary = "1.1.1.1" },
                            label = { Text("Quad9", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    OutlinedTextField(
                        value = primary,
                        onValueChange = { primary = it.trim() },
                        label = { Text("DNS اول") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = secondary,
                        onValueChange = { secondary = it.trim() },
                        label = { Text("DNS دوم") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateSettings {
                        it.copy(
                            primaryDns = primary.ifBlank { "1.1.1.1" },
                            secondaryDns = secondary.ifBlank { "8.8.8.8" }
                        )
                    }
                    showDnsDialog = false
                }) { Text("ذخیره") }
            },
            dismissButton = {
                TextButton(onClick = { showDnsDialog = false }) { Text("انصراف") }
            }
        )
    }

    if (showAdvancedCoreDialog) {
        AlertDialog(
            onDismissRequest = { showAdvancedCoreDialog = false },
            title = { Text("تنظیمات پیشرفته هسته Xray") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("فعال‌سازی Fragment (TLS)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                text = "تکه‌تکه کردن بسته اولیه TLS (برای کانفیگ‌های غیر REALITY)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.enableFragment,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableFragment = enabled) } }
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("چندمسیره‌سازی Mux", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                text = "کاهش تعداد کانکشن‌های هم‌زمان (برای REALITY Vision غیرفعال می‌ماند)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.enableMux,
                            onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableMux = enabled) } }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdvancedCoreDialog = false }) { Text("بستن") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("حریم خصوصی و نحوه عملکرد VPN") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "• سرویس VpnService اندروید صرفاً برای ایجاد تونل رمزنگاری‌شده به سروری استفاده می‌شود که خود شما در برنامه وارد کرده‌اید.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• هیچ اطلاعات شخصی، تاریخچه مرور، درخواست DNS یا لیست برنامه‌های گوشی شما جمع‌آوری یا به هیچ سروری ارسال نمی‌شود.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• تمام کانفیگ‌ها و تنظیمات مسیریابی (از جمله سایت‌های عبور مستقیم و Per-App VPN) فقط به‌صورت محلی در حافظه خصوصی دستگاه شما ذخیره می‌شوند.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• دوربین فقط در صورت کلیک روی «اسکن QR» برای خواندن کد اشتراک به‌صورت آفلاین استفاده می‌شود.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "نسخه برنامه: ${BuildConfig.VERSION_NAME} (کد ${JalaliCalendar.toPersianDigits(BuildConfig.VERSION_CODE)}) · $xrayVersion",
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyCyan
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("متوجه شدم") }
            }
        )
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text("لاگ‌های هسته Xray") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = if (logs.isEmpty()) "هنوز لاگی ثبت نشده است." else logs.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsDialog = false }) { Text("بستن") }
            },
            dismissButton = {
                TextButton(onClick = onClearLogs) { Text("پاک‌کردن") }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronLeft,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSwitchNavRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRowClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(6.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronLeft,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
