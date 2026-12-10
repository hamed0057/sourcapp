package com.sourcvpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sourcvpn.app.data.ApnGuideData
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.ui.i18n.LocalAppStrings
import com.sourcvpn.app.ui.theme.AmberWarn
import com.sourcvpn.app.ui.theme.MintEmerald
import com.sourcvpn.app.ui.theme.SkyCyan
import com.sourcvpn.app.util.ApnSettingsLauncher
import com.sourcvpn.app.util.JalaliCalendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApnGuideScreen(
    onBack: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val lang = strings.language
    fun tr(fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
        AppLanguage.FA -> fa
    }
    val clipboard = LocalClipboardManager.current
    // Automatically pre-select the user's phone brand (Samsung, Xiaomi, Huawei, or Stock Android)
    var selectedBrandId by remember { mutableStateOf(ApnSettingsLauncher.detectBrandGuideId()) }
    val selectedBrand = ApnGuideData.brandGuides.firstOrNull { it.id == selectedBrandId }
        ?: ApnGuideData.brandGuides.first()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.apnGuideTitle, style = MaterialTheme.typography.titleLarge) },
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Primary OEM-aware button (reliably opens Mobile Network / SIM / Connections on Samsung, Xiaomi, Huawei, Pixel)
            Button(
                onClick = {
                    val outcome = ApnSettingsLauncher.openMobileNetworkOrApnSettings(context)
                    onToast(outcome.feedbackFa)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MintEmerald,
                    contentColor = Color(0xFF04221B)
                )
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("باز کردن تنظیمات شبکه موبایل و APN", "Open Mobile Network & APN Settings", "Открыть настройки мобильной сети и APN"), style = MaterialTheme.typography.labelLarge)
            }

            // Secondary direct APN attempt button (for ROMs that allow direct APN activity with sub_id)
            OutlinedButton(
                onClick = {
                    val outcome = ApnSettingsLauncher.openDirectApnPageWithFallback(context)
                    onToast(outcome.feedbackFa)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.SettingsEthernet, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("تلاش ورود مستقیم به لیست APN سیم‌کارت", "Open SIM APN List Directly", "Открыть список APN SIM-карты"), style = MaterialTheme.typography.labelMedium)
            }

            // Brand Selector Chips (Samsung, Xiaomi, Huawei, Pixel/AOSP)
            Text(
                text = tr("برند گوشی خود را انتخاب کنید:", "Select your phone brand:", "Выберите марку телефона:"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ApnGuideData.brandGuides.forEach { guide ->
                    val shortTitle = when (guide.id) {
                        "samsung" -> tr("سامسونگ", "Samsung", "Samsung")
                        "xiaomi" -> tr("شیائومی / پوکو", "Xiaomi / POCO", "Xiaomi / POCO")
                        "huawei" -> tr("هواوی / آنر", "Huawei / Honor", "Huawei / Honor")
                        else -> tr("پیکسل و سایر", "Pixel & Others", "Pixel и другие")
                    }
                    FilterChip(
                        selected = guide.id == selectedBrandId,
                        onClick = { selectedBrandId = guide.id },
                        label = { Text(shortTitle, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SkyCyan.copy(alpha = 0.22f),
                            selectedLabelColor = SkyCyan
                        )
                    )
                }
            }

            // Selected Brand Step-by-step Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = selectedBrand.brandNameFa,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SkyCyan.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = selectedBrand.pathBreadcrumbsFa,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = SkyCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }

                    selectedBrand.stepsFa.forEachIndexed { idx, stepText ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MintEmerald.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.formatDigits(idx + 1),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MintEmerald
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stepText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberWarn.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.Lightbulb, null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = selectedBrand.proTipFa,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Operator Presets Table
            Text(
                text = tr(
                    "مقادیر دقیق APN اپراتورهای ایران (با یک لمس کپی کنید):",
                    "Iranian Carrier APN Values (tap to copy):",
                    "Параметры APN операторов (нажмите для копирования):"
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            ApnGuideData.operatorPresets.forEach { preset ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SimCard, null, tint = MintEmerald, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = preset.operatorNameFa,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CopyableApnField(
                                modifier = Modifier.weight(1f),
                                label = "Name",
                                value = preset.nameField,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(preset.nameField))
                                    onToast("مقدار Name (${preset.nameField}) کپی شد.")
                                }
                            )
                            CopyableApnField(
                                modifier = Modifier.weight(1f),
                                label = "APN",
                                value = preset.apnField,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(preset.apnField))
                                    onToast("مقدار APN (${preset.apnField}) کپی شد.")
                                }
                            )
                        }

                        Text(
                            text = "• ${preset.protocolRecommendationFa}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SkyCyan
                        )
                        Text(
                            text = preset.tipFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun CopyableApnField(
    modifier: Modifier,
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "کپی", tint = MintEmerald, modifier = Modifier.size(16.dp))
            }
        }
    }
}
