package com.sourcvpn.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.sourcvpn.app.R
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.ThemeMode
import com.sourcvpn.app.ui.i18n.AppStrings
import com.sourcvpn.app.ui.i18n.LocalAppStrings

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold)
)

// Signature SourcVPN Cosmic Neon Palette (harmonized with the SourcVPN shield logo)
val MintEmerald = Color(0xFF00E5B0)
val DeepEmerald = Color(0xFF00B88D)
val SkyCyan = Color(0xFF22D3EE)
val NeonMagenta = Color(0xFFD946EF)
val AmberWarn = Color(0xFFF59E0B)
val CoralError = Color(0xFFEF4444)
val PurpleAccent = Color(0xFFA855F7)

val DarkBg = Color(0xFF070918)
val DarkSurface = Color(0xFF10152B)
val DarkSurfaceElevated = Color(0xFF171E3A)
val DarkOutline = Color(0xFF252E52)

val LightBg = Color(0xFFF4F6FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFEBEEF8)
val LightOutline = Color(0xFFD4DDF0)

private val SourcDarkColorScheme = darkColorScheme(
    primary = MintEmerald,
    onPrimary = Color(0xFF04221B),
    primaryContainer = Color(0xFF0B372F),
    onPrimaryContainer = Color(0xFF8FFCE0),
    secondary = SkyCyan,
    onSecondary = Color(0xFF05222B),
    secondaryContainer = Color(0xFF113147),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = PurpleAccent,
    background = DarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = Color(0xFF98A4C2),
    outline = DarkOutline,
    outlineVariant = Color(0xFF1D2542),
    error = CoralError,
    onError = Color.White,
    errorContainer = Color(0xFF3B151B),
    onErrorContainer = Color(0xFFFCA5A5)
)

private val SourcLightColorScheme = lightColorScheme(
    primary = Color(0xFF009B77),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAF0),
    onPrimaryContainer = Color(0xFF00382A),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF073B5C),
    tertiary = Color(0xFF7C3AED),
    background = LightBg,
    onBackground = Color(0xFF0F172A),
    surface = LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = Color(0xFF475569),
    outline = LightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private fun buildTypography(fontFamily: FontFamily) = Typography(
    headlineLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val SourcTypography = buildTypography(VazirmatnFontFamily)
val LatinCyrillicTypography = buildTypography(FontFamily.SansSerif)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SourcVpnTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    language: AppLanguage = AppLanguage.FA,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) SourcDarkColorScheme else SourcLightColorScheme
    val layoutDirection = if (language == AppLanguage.FA) LayoutDirection.Rtl else LayoutDirection.Ltr
    val typography = if (language == AppLanguage.FA) SourcTypography else LatinCyrillicTypography
    val strings = AppStrings.forLanguage(language)

    val view = LocalView.current
    if (!view.isInEditMode) {
        val statusBarColorArgb = colorScheme.background.toArgb()
        val navBarColorArgb = colorScheme.surface.toArgb()
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            @Suppress("DEPRECATION")
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            @Suppress("DEPRECATION")
            window.statusBarColor = statusBarColorArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = navBarColorArgb
            window.decorView.setBackgroundColor(statusBarColorArgb)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
