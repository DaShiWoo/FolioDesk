package com.example.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class AppThemeMode(val id: String) {
    PAPER_LIGHT("paper_light"),
    SEPIA("sepia"),
    INK_DARK("ink_dark");

    companion object {
        fun fromId(id: String?): AppThemeMode = entries.firstOrNull { it.id == id } ?: PAPER_LIGHT
    }
}

// Warm Paper Light Palette
val PaperBackground = Color(0xFFFAF7F2)
val PaperSurface = Color(0xFFFAF7F2)
val PaperSurfaceLow = Color(0xFFF5F0E7)
val PaperSurfaceContainer = Color(0xFFF2ECE1)
val PaperSurfaceHigh = Color(0xFFEBE3D5)
val PaperSurfaceCard = Color(0xFFFFFDF9)
val PaperInk = Color(0xFF1E1B18)
val PaperInkMuted = Color(0xFF5D564E)
val PaperOutline = Color(0xFFD9CFC0)
val PaperOutlineVariant = Color(0xFFE7DFD2)
val PaperPrimary = Color(0xFF2B5B4E)
val PaperOnPrimary = Color(0xFFFFFFFF)
val PaperPrimaryContainer = Color(0xFFD5E9E2)
val PaperOnPrimaryContainer = Color(0xFF0E342A)
val PaperSecondary = Color(0xFFB85D3B)
val PaperOnSecondary = Color(0xFFFFFFFF)
val PaperSecondaryContainer = Color(0xFFF7DFD5)
val PaperOnSecondaryContainer = Color(0xFF4D1F0D)
val PaperTertiary = Color(0xFF4A5D7A)
val PaperOnTertiary = Color(0xFFFFFFFF)
val PaperTertiaryContainer = Color(0xFFDCE4F2)
val PaperOnTertiaryContainer = Color(0xFF1B2B42)
val PaperError = Color(0xFFB33A3A)
val PaperErrorContainer = Color(0xFFFADAD9)

// Amber Parchment Sepia Palette
val SepiaBackground = Color(0xFFF4ECD8)
val SepiaSurface = Color(0xFFF4ECD8)
val SepiaSurfaceLow = Color(0xFFEEE4CC)
val SepiaSurfaceContainer = Color(0xFFEAE0C8)
val SepiaSurfaceHigh = Color(0xFFE2D5B8)
val SepiaSurfaceCard = Color(0xFFF9F3E3)
val SepiaInk = Color(0xFF3B2F23)
val SepiaInkMuted = Color(0xFF6B5844)
val SepiaOutline = Color(0xFFCCBCA0)
val SepiaOutlineVariant = Color(0xFFDCD0B9)
val SepiaPrimary = Color(0xFF7A4B2A)
val SepiaOnPrimary = Color(0xFFFFFAF2)
val SepiaPrimaryContainer = Color(0xFFEBD3BC)
val SepiaOnPrimaryContainer = Color(0xFF3B1E0A)
val SepiaSecondary = Color(0xFF2E6153)
val SepiaOnSecondary = Color(0xFFFFFFFF)
val SepiaSecondaryContainer = Color(0xFFD2E5DF)
val SepiaOnSecondaryContainer = Color(0xFF10362C)
val SepiaTertiary = Color(0xFF5B4D78)
val SepiaOnTertiary = Color(0xFFFFFFFF)
val SepiaTertiaryContainer = Color(0xFFE3DCEF)
val SepiaOnTertiaryContainer = Color(0xFF271D3D)

// Ink Night Dark Palette (OLED-friendly warm charcoal)
val NightBackground = Color(0xFF141311)
val NightSurface = Color(0xFF141311)
val NightSurfaceLow = Color(0xFF1B1916)
val NightSurfaceContainer = Color(0xFF1F1D1A)
val NightSurfaceHigh = Color(0xFF282521)
val NightSurfaceCard = Color(0xFF23201C)
val NightInk = Color(0xFFEAE3D5)
val NightInkMuted = Color(0xFFA99F8F)
val NightOutline = Color(0xFF474139)
val NightOutlineVariant = Color(0xFF342F29)
val NightPrimary = Color(0xFF6BB39B)
val NightOnPrimary = Color(0xFF0A2A20)
val NightPrimaryContainer = Color(0xFF1D4337)
val NightOnPrimaryContainer = Color(0xFFC5EBDC)
val NightSecondary = Color(0xFFE08B67)
val NightOnSecondary = Color(0xFF3D1708)
val NightSecondaryContainer = Color(0xFF5A2B18)
val NightOnSecondaryContainer = Color(0xFFFBDCCF)
val NightTertiary = Color(0xFF9BB4DB)
val NightOnTertiary = Color(0xFF15253E)
val NightTertiaryContainer = Color(0xFF2B3B54)
val NightOnTertiaryContainer = Color(0xFFDCE6F7)
val NightError = Color(0xFFE57373)
val NightErrorContainer = Color(0xFF5C1E1E)

val PaperLightColorScheme = lightColorScheme(
    primary = PaperPrimary,
    onPrimary = PaperOnPrimary,
    primaryContainer = PaperPrimaryContainer,
    onPrimaryContainer = PaperOnPrimaryContainer,
    secondary = PaperSecondary,
    onSecondary = PaperOnSecondary,
    secondaryContainer = PaperSecondaryContainer,
    onSecondaryContainer = PaperOnSecondaryContainer,
    tertiary = PaperTertiary,
    onTertiary = PaperOnTertiary,
    tertiaryContainer = PaperTertiaryContainer,
    onTertiaryContainer = PaperOnTertiaryContainer,
    background = PaperBackground,
    onBackground = PaperInk,
    surface = PaperSurface,
    onSurface = PaperInk,
    surfaceVariant = PaperSurfaceContainer,
    onSurfaceVariant = PaperInkMuted,
    surfaceContainerLowest = PaperSurfaceCard,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceHigh,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = PaperError,
    errorContainer = PaperErrorContainer
)

val SepiaColorScheme = lightColorScheme(
    primary = SepiaPrimary,
    onPrimary = SepiaOnPrimary,
    primaryContainer = SepiaPrimaryContainer,
    onPrimaryContainer = SepiaOnPrimaryContainer,
    secondary = SepiaSecondary,
    onSecondary = SepiaOnSecondary,
    secondaryContainer = SepiaSecondaryContainer,
    onSecondaryContainer = SepiaOnSecondaryContainer,
    tertiary = SepiaTertiary,
    onTertiary = SepiaOnTertiary,
    tertiaryContainer = SepiaTertiaryContainer,
    onTertiaryContainer = SepiaOnTertiaryContainer,
    background = SepiaBackground,
    onBackground = SepiaInk,
    surface = SepiaSurface,
    onSurface = SepiaInk,
    surfaceVariant = SepiaSurfaceContainer,
    onSurfaceVariant = SepiaInkMuted,
    surfaceContainerLowest = SepiaSurfaceCard,
    surfaceContainerLow = SepiaSurfaceLow,
    surfaceContainer = SepiaSurfaceContainer,
    surfaceContainerHigh = SepiaSurfaceHigh,
    outline = SepiaOutline,
    outlineVariant = SepiaOutlineVariant,
    error = PaperError,
    errorContainer = PaperErrorContainer
)

val InkDarkColorScheme = darkColorScheme(
    primary = NightPrimary,
    onPrimary = NightOnPrimary,
    primaryContainer = NightPrimaryContainer,
    onPrimaryContainer = NightOnPrimaryContainer,
    secondary = NightSecondary,
    onSecondary = NightOnSecondary,
    secondaryContainer = NightSecondaryContainer,
    onSecondaryContainer = NightOnSecondaryContainer,
    tertiary = NightTertiary,
    onTertiary = NightOnTertiary,
    tertiaryContainer = NightTertiaryContainer,
    onTertiaryContainer = NightOnTertiaryContainer,
    background = NightBackground,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceContainer,
    onSurfaceVariant = NightInkMuted,
    surfaceContainerLowest = NightSurfaceCard,
    surfaceContainerLow = NightSurfaceLow,
    surfaceContainer = NightSurfaceContainer,
    surfaceContainerHigh = NightSurfaceHigh,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    error = NightError,
    errorContainer = NightErrorContainer
)

@Immutable
data class SyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val propertyKey: Color,
    val comment: Color,
    val typeOrTag: Color,
    val punctuation: Color,
    val codeBackground: Color,
    val gutterText: Color
)

@Immutable
data class FolioExtendedColors(
    val badgePdf: Color,
    val badgeWord: Color,
    val badgeSheet: Color,
    val badgeSlides: Color,
    val badgeMarkdown: Color,
    val badgeCode: Color,
    val badgeBook: Color,
    val highlightYellow: Color,
    val highlightMint: Color,
    val highlightRose: Color,
    val syntax: SyntaxColors
)

val PaperLightExtended = FolioExtendedColors(
    badgePdf = Color(0xFFA93226),
    badgeWord = Color(0xFF28558A),
    badgeSheet = Color(0xFF236B4E),
    badgeSlides = Color(0xFFB56922),
    badgeMarkdown = Color(0xFF3E4A59),
    badgeCode = Color(0xFF5E4182),
    badgeBook = Color(0xFF8C3B58),
    highlightYellow = Color(0xFFF6E7A1),
    highlightMint = Color(0xFFCDE9DA),
    highlightRose = Color(0xFFF5D1CC),
    syntax = SyntaxColors(
        keyword = Color(0xFF8C2D52),
        string = Color(0xFF246A47),
        number = Color(0xFFB3531D),
        propertyKey = Color(0xFF224F85),
        comment = Color(0xFF7D7469),
        typeOrTag = Color(0xFF6B3F8C),
        punctuation = Color(0xFF635B51),
        codeBackground = Color(0xFFF0EAE0),
        gutterText = Color(0xFF8E8579)
    )
)

val SepiaExtended = FolioExtendedColors(
    badgePdf = Color(0xFF9C3024),
    badgeWord = Color(0xFF2D547E),
    badgeSheet = Color(0xFF28634B),
    badgeSlides = Color(0xFFA65E1E),
    badgeMarkdown = Color(0xFF4F463B),
    badgeCode = Color(0xFF5D4378),
    badgeBook = Color(0xFF823850),
    highlightYellow = Color(0xFFECD88A),
    highlightMint = Color(0xFFC4DFCE),
    highlightRose = Color(0xFFEDC5BE),
    syntax = SyntaxColors(
        keyword = Color(0xFF852D46),
        string = Color(0xFF246142),
        number = Color(0xFFA64B17),
        propertyKey = Color(0xFF264E7A),
        comment = Color(0xFF82725C),
        typeOrTag = Color(0xFF633E7D),
        punctuation = Color(0xFF6D5D4B),
        codeBackground = Color(0xFFE7DBC2),
        gutterText = Color(0xFF8A7A63)
    )
)

val InkDarkExtended = FolioExtendedColors(
    badgePdf = Color(0xFFE57368),
    badgeWord = Color(0xFF7AA7E0),
    badgeSheet = Color(0xFF6CC4A1),
    badgeSlides = Color(0xFFE6A360),
    badgeMarkdown = Color(0xFFB6C0CC),
    badgeCode = Color(0xFFB799E6),
    badgeBook = Color(0xFFE38BA8),
    highlightYellow = Color(0xFF5C4E1F),
    highlightMint = Color(0xFF1F4D3B),
    highlightRose = Color(0xFF5A2B2B),
    syntax = SyntaxColors(
        keyword = Color(0xFFE389A9),
        string = Color(0xFF87CFA5),
        number = Color(0xFFE8A472),
        propertyKey = Color(0xFF8AB8EB),
        comment = Color(0xFF857D71),
        typeOrTag = Color(0xFFC2A2ED),
        punctuation = Color(0xFFA39A8E),
        codeBackground = Color(0xFF1A1815),
        gutterText = Color(0xFF6F685E)
    )
)
