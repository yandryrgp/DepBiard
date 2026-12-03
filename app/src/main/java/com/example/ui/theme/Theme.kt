package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class DeptBoardExtraColors(
    val headerBackground: Color,
    val headerContent: Color,
    val chatWallpaper: Color,
    val chatWallpaperPattern: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color,
    val incomingBubble: Color,
    val onIncomingBubble: Color,
    val storyRingActive: Color,
    val storyRingSeen: Color,
    val tickRead: Color,
    val unreadBadge: Color,
    val onUnreadBadge: Color
)

private val LightExtraColors = DeptBoardExtraColors(
    headerBackground = WhatsAppEmerald,
    headerContent = WhatsAppOnEmerald,
    chatWallpaper = ChatWallpaperLight,
    chatWallpaperPattern = ChatWallpaperPatternLight,
    outgoingBubble = OutgoingBubbleLight,
    onOutgoingBubble = OnSurfaceLight,
    incomingBubble = IncomingBubbleLight,
    onIncomingBubble = OnSurfaceLight,
    storyRingActive = WhatsAppGreen,
    storyRingSeen = StoryRingSeenLight,
    tickRead = WhatsAppBlueTick,
    unreadBadge = WhatsAppGreen,
    onUnreadBadge = WhatsAppOnGreen
)

private val DarkExtraColors = DeptBoardExtraColors(
    headerBackground = SurfaceVariantDark,
    headerContent = OnSurfaceDark,
    chatWallpaper = ChatWallpaperDark,
    chatWallpaperPattern = ChatWallpaperPatternDark,
    outgoingBubble = OutgoingBubbleDark,
    onOutgoingBubble = OnSurfaceDark,
    incomingBubble = IncomingBubbleDark,
    onIncomingBubble = OnSurfaceDark,
    storyRingActive = WhatsAppEmeraldDark,
    storyRingSeen = StoryRingSeenDark,
    tickRead = WhatsAppBlueTickDark,
    unreadBadge = WhatsAppEmeraldDark,
    onUnreadBadge = WhatsAppOnEmeraldDark
)

val LocalDeptBoardExtraColors = staticCompositionLocalOf { LightExtraColors }

private val LightColorScheme = lightColorScheme(
    primary = WhatsAppEmerald,
    onPrimary = WhatsAppOnEmerald,
    primaryContainer = WhatsAppMintContainer,
    onPrimaryContainer = WhatsAppOnMintContainer,
    secondary = WhatsAppTeal,
    onSecondary = WhatsAppOnGreen,
    secondaryContainer = WhatsAppSecondaryContainer,
    onSecondaryContainer = WhatsAppOnSecondaryContainer,
    tertiary = WhatsAppAmber,
    onTertiary = WhatsAppOnAmber,
    tertiaryContainer = WhatsAppAmberContainer,
    onTertiaryContainer = WhatsAppOnAmberContainer,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = BackgroundLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight
)

private val DarkColorScheme = darkColorScheme(
    primary = WhatsAppEmeraldDark,
    onPrimary = WhatsAppOnEmeraldDark,
    primaryContainer = WhatsAppMintContainerDark,
    onPrimaryContainer = WhatsAppOnMintContainerDark,
    secondary = WhatsAppSecondaryDark,
    onSecondary = WhatsAppOnSecondaryDark,
    secondaryContainer = WhatsAppSecondaryContainerDark,
    onSecondaryContainer = WhatsAppOnSecondaryContainerDark,
    tertiary = AmberTertiaryDark,
    onTertiary = AmberOnTertiaryDark,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberOnContainerDark,
    background = BackgroundDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark
)

val DeptBoardShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object DeptBoardThemeTokens {
    val extraColors: DeptBoardExtraColors
        @Composable get() = LocalDeptBoardExtraColors.current
}

@Composable
fun DeptBoardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extra = if (darkTheme) DarkExtraColors else LightExtraColors

    CompositionLocalProvider(LocalDeptBoardExtraColors provides extra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = DeptBoardShapes,
            content = content
        )
    }
}
