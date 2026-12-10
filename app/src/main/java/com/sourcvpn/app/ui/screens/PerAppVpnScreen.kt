package com.sourcvpn.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.util.JalaliCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledAppItem(
    val packageName: String,
    val label: String
)

private val popularPackagesPreset = listOf(
    "تلگرام" to listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
    "اینستاگرام" to listOf("com.instagram.android"),
    "واتساپ" to listOf("com.whatsapp", "com.whatsapp.w4b"),
    "یوتیوب" to listOf("com.google.android.youtube"),
    "کروم" to listOf("com.android.chrome")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerAppVpnScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val lang = strings.language
    fun tr(fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
                    InstalledAppItem(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedWith(
                    compareByDescending<InstalledAppItem> { settings.selectedAppPackages.contains(it.packageName) }
                        .thenBy { it.label.lowercase() }
                )
        }
    }

    val filteredApps = remember(installedApps, searchQuery, settings.selectedAppPackages) {
        val q = searchQuery.trim().lowercase()
        val list = if (q.isBlank()) installedApps else {
            installedApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        list.sortedWith(
            compareByDescending<InstalledAppItem> { settings.selectedAppPackages.contains(it.packageName) }
                .thenBy { it.label.lowercase() }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.perAppTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Enable / Disable Split Tunneling Switch
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("فعال‌سازی تفکیک برنامه‌ها", "Enable Per-App Split Tunneling", "Включить разделение приложений"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = tr(
                                    "پس از تغییر، یک بار VPN را قطع و وصل کنید تا اعمال شود.",
                                    "Reconnect VPN once after changing apps to apply.",
                                    "Переподключите VPN после изменения списка приложений."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.perAppVpnEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(perAppVpnEnabled = enabled) }
                            }
                        )
                    }

                    if (settings.perAppVpnEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.perAppOnlySelectedUseVpn,
                                onClick = { onUpdateSettings { it.copy(perAppOnlySelectedUseVpn = true) } },
                                label = { Text(tr("فقط انتخابی‌ها با VPN", "Only selected use VPN", "Только выбранные через VPN"), style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = !settings.perAppOnlySelectedUseVpn,
                                onClick = { onUpdateSettings { it.copy(perAppOnlySelectedUseVpn = false) } },
                                label = { Text(tr("انتخابی‌ها بدون VPN", "Bypass selected apps", "Выбранные без VPN"), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            if (settings.perAppVpnEnabled) {
                // Quick select popular Iranian user apps (Telegram, Instagram, WhatsApp...)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    popularPackagesPreset.forEach { (labelFa, pkgs) ->
                        val chipLabel = when (labelFa) {
                            "تلگرام" -> tr("تلگرام", "Telegram", "Telegram")
                            "اینستاگرام" -> tr("اینستاگرام", "Instagram", "Instagram")
                            "واتساپ" -> tr("واتساپ", "WhatsApp", "WhatsApp")
                            "یوتیوب" -> tr("یوتیوب", "YouTube", "YouTube")
                            "کروم" -> tr("کروم", "Chrome", "Chrome")
                            else -> labelFa
                        }
                        val installedMatches = installedApps.map { it.packageName }.filter { it in pkgs }
                        if (installedMatches.isNotEmpty()) {
                            val allSelected = installedMatches.all { it in settings.selectedAppPackages }
                            FilterChip(
                                selected = allSelected,
                                onClick = {
                                    onUpdateSettings { st ->
                                        val next = st.selectedAppPackages.toMutableSet()
                                        if (allSelected) next.removeAll(installedMatches.toSet())
                                        else next.addAll(installedMatches)
                                        st.copy(selectedAppPackages = next)
                                    }
                                },
                                label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(tr("جستجوی نام برنامه...", "Search app name...", "Поиск приложения...")) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = when (lang) {
                        AppLanguage.EN -> "${settings.selectedAppPackages.size} of ${installedApps.size} apps selected"
                        AppLanguage.RU -> "Выбрано ${settings.selectedAppPackages.size} из ${installedApps.size} приложений"
                        AppLanguage.FA -> "${JalaliCalendar.toPersianDigits(settings.selectedAppPackages.size)} برنامه انتخاب شده از ${JalaliCalendar.toPersianDigits(installedApps.size)} برنامه"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyCyan
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        val checked = settings.selectedAppPackages.contains(app.packageName)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings { st ->
                                        val next = st.selectedAppPackages.toMutableSet()
                                        if (checked) next.remove(app.packageName) else next.add(app.packageName)
                                        st.copy(selectedAppPackages = next)
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (checked) MintEmerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (checked) MintEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        onUpdateSettings { st ->
                                            val next = st.selectedAppPackages.toMutableSet()
                                            if (isChecked) next.add(app.packageName) else next.remove(app.packageName)
                                            st.copy(selectedAppPackages = next)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
