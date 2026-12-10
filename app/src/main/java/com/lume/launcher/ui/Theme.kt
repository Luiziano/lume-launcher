package com.lume.launcher.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Âmbar da Lume (fundo de botões, destaque do gráfico, balão do usuário). */
val Amber = Color(0xFFFFB020)
val Success = Color(0xFF30B85C)
val Warn = Color(0xFFFF7A45)

/** Paleta que acompanha o tema claro/escuro do celular, no estilo iOS (vidro sobre o papel de parede). */
data class LumeColors(
    val dark: Boolean,
    val text: Color,
    val muted: Color,
    val accentText: Color,
    val scrim: Color,
    val screen: Color,
    val card: Color,
    val glass: Color,
    val glassBorder: Color,
)

private val DarkPalette = LumeColors(
    dark = true,
    text = Color(0xFFF5F5F7),
    muted = Color(0xFFA1A1AA),
    accentText = Color(0xFFFFC266),
    scrim = Color.Black.copy(alpha = 0.28f),
    screen = Color(0xF00B0D14),
    card = Color(0xFF1C1D24),
    glass = Color(0xFF1C1C1E).copy(alpha = 0.74f),
    glassBorder = Color.White.copy(alpha = 0.12f),
)

private val LightPalette = LumeColors(
    dark = false,
    text = Color(0xFF111111),
    muted = Color(0xFF5B6472),
    accentText = Color(0xFFB86E00),
    scrim = Color.White.copy(alpha = 0.12f),
    screen = Color(0xF2F4F6FA),
    card = Color(0xFFFFFFFF),
    glass = Color.White.copy(alpha = 0.84f),
    glassBorder = Color.White.copy(alpha = 0.95f),
)

val LocalLume = staticCompositionLocalOf { DarkPalette }

/** Paleta clara ou escura, para telas que deixam escolher o tema por conta própria (ex.: lista de apps). */
fun lumePalette(dark: Boolean): LumeColors = if (dark) DarkPalette else LightPalette

/** Atalho para as cores do tema atual: C.text, C.glass… */
val C: LumeColors
    @Composable @ReadOnlyComposable get() = LocalLume.current

/**
 * Cor para textos soltos sobre o papel de parede (fora dos cartões):
 * escura se o papel de parede for claro, branca se for escuro.
 */
@Composable
fun rememberOnWallpaper(): Color {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember {
        val light = runCatching {
            val colors = android.app.WallpaperManager.getInstance(ctx)
                .getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
            if (colors == null) false
            else if (android.os.Build.VERSION.SDK_INT >= 31)
                colors.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
            else colors.primaryColor.luminance() > 0.55f
        }.getOrDefault(false)
        if (light) Color(0xFF111111) else Color.White
    }
}

@Composable
fun LumeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = Amber, onPrimary = Color(0xFF1A1300),
        background = Color.Transparent, surface = p.card,
        surfaceVariant = Color(0xFF26272E), onSurface = p.text, onBackground = p.text,
    ) else lightColorScheme(
        primary = Amber, onPrimary = Color(0xFF1A1300),
        background = Color.Transparent, surface = p.card,
        surfaceVariant = Color(0xFFE9ECF2), onSurface = p.text, onBackground = p.text,
    )
    CompositionLocalProvider(LocalLume provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

val MicIcon: ImageVector by lazy {
    ImageVector.Builder("Mic", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(
            "M12,14c1.66,0 3,-1.34 3,-3V5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3z" +
                "M17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"
        ),
        fill = SolidColor(Color.White)
    ).build()
}
