package com.yang.multiaccountswitcher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.net.URI

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D63DC),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FF),
    onPrimaryContainer = Color(0xFF001C4D),
    secondary = Color(0xFF4F5E78),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7EEF9),
    onSecondaryContainer = Color(0xFF11233F),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF181C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181C24),
    surfaceVariant = Color(0xFFECF0F6),
    onSurfaceVariant = Color(0xFF566070),
    surfaceContainerLow = Color(0xFFF1F4FA),
    error = Color(0xFFC62828),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB4FF),
    onPrimary = Color(0xFF002E75),
    primaryContainer = Color(0xFF104294),
    onPrimaryContainer = Color(0xFFDCE7FF),
    secondary = Color(0xFFB7C6DF),
    onSecondary = Color(0xFF223048),
    secondaryContainer = Color(0xFF2B3952),
    onSecondaryContainer = Color(0xFFE3ECFA),
    background = Color(0xFF10141B),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF171C24),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF232A36),
    onSurfaceVariant = Color(0xFFA0AAB9),
    surfaceContainerLow = Color(0xFF151A22),
    error = Color(0xFFFF8A80),
)

val WarmGreen = Color(0xFF2E9E5B)

private val AccountPalette = listOf(
    Color(0xFF1D63DC),
    Color(0xFF00897B),
    Color(0xFF7B4CDF),
    Color(0xFFE56B24),
    Color(0xFFC23B68),
    Color(0xFF2E7D32),
    Color(0xFF00838F),
    Color(0xFF5C6BC0),
    Color(0xFFB7791F),
    Color(0xFF455A64),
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
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
