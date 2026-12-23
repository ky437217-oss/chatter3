package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class ChatterPalette(
    val outgoingBubble: Color,
    val outgoingBubbleText: Color,
    val incomingBubble: Color,
    val incomingBubbleText: Color,
    val chatMeta: Color,
    val readTick: Color,
    val onlineDot: Color,
    val unreadBadge: Color,
    val chatWallpaperScrim: Color,
    val isDark: Boolean
)

val LocalChatterPalette = staticCompositionLocalOf {
    ChatterPalette(
        outgoingBubble = OutgoingBubbleLight,
        outgoingBubbleText = OutgoingBubbleTextLight,
        incomingBubble = IncomingBubbleLight,
        incomingBubbleText = IncomingBubbleTextLight,
        chatMeta = ChatMetaLight,
        readTick = ReadTickCyan,
        onlineDot = OnlineCyan,
        unreadBadge = UnreadBadgeCoral,
        chatWallpaperScrim = Color(0x14F4F5FB),
        isDark = false
    )
}

private val LightColorScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = IndigoOnPrimary,
    primaryContainer = IndigoPrimaryContainer,
    onPrimaryContainer = IndigoOnPrimaryContainer,
    secondary = CoralSecondary,
    onSecondary = CoralOnSecondary,
    secondaryContainer = CoralSecondaryContainer,
    onSecondaryContainer = CoralOnSecondaryContainer,
    tertiary = CyanTertiary,
    onTertiary = CyanOnTertiary,
    tertiaryContainer = CyanTertiaryContainer,
    onTertiaryContainer = CyanOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = ErrorRed,
    errorContainer = ErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF87171),
    errorContainer = ErrorContainerDark
)

val ChatterShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ChatterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val palette = if (darkTheme) {
        ChatterPalette(
            outgoingBubble = OutgoingBubbleDark,
            outgoingBubbleText = OutgoingBubbleTextDark,
            incomingBubble = IncomingBubbleDark,
            incomingBubbleText = IncomingBubbleTextDark,
            chatMeta = ChatMetaDark,
            readTick = ReadTickCyan,
            onlineDot = OnlineCyan,
            unreadBadge = UnreadBadgeCoral,
            chatWallpaperScrim = Color(0xF00B0D17),
            isDark = true
        )
    } else {
        ChatterPalette(
            outgoingBubble = OutgoingBubbleLight,
            outgoingBubbleText = OutgoingBubbleTextLight,
            incomingBubble = IncomingBubbleLight,
            incomingBubbleText = IncomingBubbleTextLight,
            chatMeta = ChatMetaLight,
            readTick = ReadTickCyan,
            onlineDot = OnlineCyan,
            unreadBadge = UnreadBadgeCoral,
            chatWallpaperScrim = Color(0x45F4F5FB),
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalChatterPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ChatterShapes,
            content = content
        )
    }
}

object ChatterThemeExtras {
    val palette: ChatterPalette
        @Composable get() = LocalChatterPalette.current
}
