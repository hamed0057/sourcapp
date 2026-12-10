package com.sourcvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.data.DirectBypassCatalog
import com.sourcvpn.app.data.DirectBypassCategory
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.CoralError
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.util.JalaliCalendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectDomainsScreen(
    settings: AppSettings,
    isVpnConnected: Boolean,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onReconnectVpn: () -> Unit,
    onToast: (String) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalAppStrings.current
    val lang = strings.language
    fun tr(fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }
    var customInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var dirtyWhileConnected by remember { mutableStateOf(false) }

    val disabledIds = settings.disabledDirectPresetIds.orEmpty()
    val customDomains = settings.customDirectDomains.orEmpty()
    val enabledPresetsCount = DirectBypassCatalog.presets.count { it.id !in disabledIds }

    val filteredByCategory = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        DirectBypassCategory.entries.mapNotNull { cat ->
            val itemsInCat = DirectBypassCatalog.presets.filter { preset ->
                preset.category == cat && (
                    q.isBlank() ||
                        preset.titleFa.lowercase().contains(q) ||
                        preset.subtitleFa.lowercase().contains(q) ||
                        preset.domains.any { it.contains(q) }
                    )
            }
            if (itemsInCat.isEmpty()) null else (cat to itemsInCat)
        }
    }

    fun markDirtyIfConnected() {
        if (isVpnConnected) dirtyWhileConnected = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.directBypassTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Master Toggle Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Language, null, tint = MintEmerald, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("فعال بودن عبور مستقیم (بدون VPN)", "Enable Direct Bypass (No VPN)", "Включить прямой обход (без VPN)"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = when (lang) {
                                    AppLanguage.EN -> "$enabledPresetsCount presets & ${customDomains.size} custom domains active"
                                    AppLanguage.RU -> "Активно: $enabledPresetsCount шаблонов и ${customDomains.size} доменов"
                                    AppLanguage.FA -> "${JalaliCalendar.toPersianDigits(enabledPresetsCount)} مورد معروف و ${JalaliCalendar.toPersianDigits(customDomains.size)} سایت شخصی فعال است"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.bypassIranDomains,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(bypassIranDomains = enabled) }
                                markDirtyIfConnected()
                            }
                        )
                    }
                }
            }

            // Reconnect hint when user edited domains while VPN is already connected
            if (dirtyWhileConnected && isVpnConnected) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SkyCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("برای اعمال تغییرات روی اتصال فعلی، اتصال مجدد بزنید.", "Reconnect VPN to apply changes to active tunnel.", "Переподключите VPN, чтобы применить изменения."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    dirtyWhileConnected = false
                                    onReconnectVpn()
                                    onToast(tr("در حال اتصال مجدد با لیست جدید...", "Reconnecting with updated list...", "Переподключение с новым списком..."))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("اعمال فوری", "Apply Now", "Применить"), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }

            // Personal Custom Domains Section
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("سایت‌های شخصی (افزودن / حذف دلخواه)", "Custom Domains (Add / Remove)", "Свои домены (добавить / удалить)"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MintEmerald
                        )
                        Text(
                            text = tr(
                                "هر دامنه یا سایتی که می‌خواهید بدون فیلترشکن و مستقیم باز شود را اینجا اضافه کنید (مثلاً example.com یا bank.ir).",
                                "Add any domain you want to access directly without VPN (e.g., example.com or bank.ir).",
                                "Добавьте домены для прямого доступа без VPN (например, example.com)."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = customInput,
                                onValueChange = { customInput = it },
                                label = { Text(tr("دامنه سایت (مثلاً mybank.ir)", "Domain (e.g. mybank.ir)", "Домен (напр. mybank.ir)")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val normalized = DirectBypassCatalog.normalizeDomainInput(customInput)
                                    if (normalized == null) {
                                        onToast(tr("دامنه معتبر نیست (مثلاً example.com یا site.ir وارد کنید).", "Invalid domain (e.g. example.com).", "Неверный домен (напр. example.com)."))
                                    } else if (customDomains.any { it.equals(normalized, ignoreCase = true) }) {
                                        onToast(tr("این دامنه قبلاً اضافه شده است.", "This domain is already added.", "Этот домен уже добавлен."))
                                    } else {
                                        onUpdateSettings { st ->
                                            st.copy(
                                                bypassIranDomains = true,
                                                customDirectDomains = listOf(normalized) + st.customDirectDomains.orEmpty()
                                            )
                                        }
                                        customInput = ""
                                        markDirtyIfConnected()
                                        onToast(tr("دامنه $normalized به عبور مستقیم اضافه شد.", "Added $normalized to direct bypass.", "Домен $normalized добавлен."))
                                    }
                                },
                                enabled = customInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = MintEmerald, contentColor = Color(0xFF04221B)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.add)
                            }
                        }

                        if (customDomains.isEmpty()) {
                            Text(
                                text = tr("هنوز سایت شخصی اضافه نکرده‌اید.", "No custom domains added yet.", "Свои домены ещё не добавлены."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                customDomains.forEach { domain ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = domain,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                                            )
                                            IconButton(
                                                onClick = {
                                                    onUpdateSettings { st ->
                                                        st.copy(
                                                            customDirectDomains = st.customDirectDomains.orEmpty()
                                                                .filterNot { it.equals(domain, ignoreCase = true) }
                                                        )
                                                    }
                                                    markDirtyIfConnected()
                                                    onToast("دامنه $domain حذف شد.")
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "حذف",
                                                    tint = CoralError,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Search & Quick Select/Clear Row for Famous Presets
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("سایت‌ها و بانک‌های معروف:", "Popular Local Sites & Banks:", "Популярные локальные сайты и банки:"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row {
                            TextButton(
                                onClick = {
                                    onUpdateSettings { it.copy(disabledDirectPresetIds = emptySet()) }
                                    markDirtyIfConnected()
                                }
                            ) { Text(tr("انتخاب همه", "Select All", "Выбрать все"), style = MaterialTheme.typography.labelSmall) }
                            TextButton(
                                onClick = {
                                    onUpdateSettings {
                                        it.copy(disabledDirectPresetIds = DirectBypassCatalog.presets.map { p -> p.id }.toSet())
                                    }
                                    markDirtyIfConnected()
                                }
                            ) { Text(tr("برداشتن همه", "Clear All", "Снять все"), style = MaterialTheme.typography.labelSmall, color = CoralError) }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text(tr("جستجوی بانک یا سایت معروف...", "Search preset sites...", "Поиск сайтов и банков...")) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Categorized Famous Iranian Banks & Sites
            items(filteredByCategory, key = { it.first.name }) { (category, presetsInCat) ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = category.titleFa,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = SkyCyan,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        presetsInCat.forEachIndexed { idx, preset ->
                            val isChecked = preset.id !in disabledIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onUpdateSettings { st ->
                                            val cur = st.disabledDirectPresetIds.orEmpty().toMutableSet()
                                            if (isChecked) cur.add(preset.id) else cur.remove(preset.id)
                                            st.copy(disabledDirectPresetIds = cur)
                                        }
                                        markDirtyIfConnected()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        onUpdateSettings { st ->
                                            val cur = st.disabledDirectPresetIds.orEmpty().toMutableSet()
                                            if (checked) cur.remove(preset.id) else cur.add(preset.id)
                                            st.copy(disabledDirectPresetIds = cur)
                                        }
                                        markDirtyIfConnected()
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = MintEmerald)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.titleFa,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = preset.subtitleFa,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (idx < presetsInCat.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
