package com.yang.multiaccountswitcher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import java.net.URI

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D63DC),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF001B4D),
    secondary = Color(0xFF4A5D8D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E9F8),
    onSecondaryContainer = Color(0xFF1A2B52),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFEAEFF7),
    onSurfaceVariant = Color(0xFF4B5565),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F4FA),
    surfaceContainer = Color(0xFFEAEFF7),
    surfaceContainerHigh = Color(0xFFE2E8F2),
    surfaceContainerHighest = Color(0xFFD8E0EC),
    outline = Color(0xFF737B8C),
    outlineVariant = Color(0xFFD5DCE8),
    error = Color(0xFFC62828),
    onError = Color.White,
    errorContainer = Color(0xFFFDE8E8),
    onErrorContainer = Color(0xFF7F1D1D),
    scrim = Color(0xFF0B1120),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB4FF),
    onPrimary = Color(0xFF002B6B),
    primaryContainer = Color(0xFF1648A8),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFB2C5FC),
    onSecondary = Color(0xFF1A2F5B),
    secondaryContainer = Color(0xFF273759),
    onSecondaryContainer = Color(0xFFDCE5FF),
    background = Color(0xFF10141B),
    onBackground = Color(0xFFE5EAF2),
    surface = Color(0xFF10141B),
    onSurface = Color(0xFFE5EAF2),
    surfaceVariant = Color(0xFF222A39),
    onSurfaceVariant = Color(0xFFA8B3C5),
    surfaceContainerLowest = Color(0xFF181E29),
    surfaceContainerLow = Color(0xFF1C2330),
    surfaceContainer = Color(0xFF222A39),
    surfaceContainerHigh = Color(0xFF2A3345),
    surfaceContainerHighest = Color(0xFF333E52),
    outline = Color(0xFF7C879B),
    outlineVariant = Color(0xFF2E384B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

@Immutable
data class ExtraColors(
    val cachedDot: Color,
    val cachedContainer: Color,
    val onCachedContainer: Color,
)

private val LightExtraColors = ExtraColors(
    cachedDot = Color(0xFF2E9E5B),
    cachedContainer = Color(0xFFE3F6EB),
    onCachedContainer = Color(0xFF0B4625),
)

private val DarkExtraColors = ExtraColors(
    cachedDot = Color(0xFF2E9E5B),
    cachedContainer = Color(0xFF124227),
    onCachedContainer = Color(0xFFB9F6CE),
)

private val LocalExtraColors = staticCompositionLocalOf { LightExtraColors }

val WarmGreen = Color(0xFF2E9E5B)

object AppTheme {
    val extraColors: ExtraColors
        @Composable get() = LocalExtraColors.current
}

private val AccountPalette = listOf(
    Color(0xFF1D63DC), // blue
    Color(0xFF15803D), // emerald
    Color(0xFF4338CA), // indigo
    Color(0xFFB45309), // amber
    Color(0xFFBE123C), // rose
    Color(0xFF0F766E), // teal
    Color(0xFF6D28D9), // violet
    Color(0xFF334155), // slate
)

fun accountBadgeColor(accountId: String): Color {
    val num = accountId.removePrefix("acc_").toIntOrNull()
    val index = if (num != null && num > 0) (num - 1) else kotlin.math.abs(accountId.hashCode())
    return AccountPalette[index % AccountPalette.size]
}

fun compactUrlLabel(url: String?, fallback: String = ""): String {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return fallback
    return runCatching {
        val uri = URI(raw)
        val host = uri.host?.removePrefix("www.") ?: return@runCatching raw
        val path = uri.path?.takeIf { it.isNotBlank() && it != "/" }.orEmpty()
        if (path.length > 18) host else host + path
    }.getOrDefault(raw)
}

@Composable
fun MultiAccountTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val extra = if (darkTheme) DarkExtraColors else LightExtraColors
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content,
        )
    }
}
