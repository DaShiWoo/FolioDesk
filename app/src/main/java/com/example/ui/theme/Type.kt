package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val NewsreaderFont = FontFamily(Font(R.font.newsreader, FontWeight.Normal))
val LoraFont = FontFamily(Font(R.font.lora, FontWeight.Normal))
val MerriweatherFont = FontFamily(Font(R.font.merriweather, FontWeight.Normal))
val PlusJakartaSansFont = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val InterFont = FontFamily(Font(R.font.inter, FontWeight.Normal))
val PtSansFont = FontFamily(Font(R.font.pt_sans, FontWeight.Normal))
val JetBrainsMonoFont = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val FiraCodeFont = FontFamily(Font(R.font.fira_code, FontWeight.Normal))

enum class AppFontChoice(
    val id: String,
    val displayName: String,
    val categoryUk: String,
    val categoryEn: String,
    val fontFamily: FontFamily
) {
    NEWSREADER("newsreader", "Newsreader", "Книжкова антиква", "Editorial Serif", NewsreaderFont),
    LORA("lora", "Lora", "Тепла антиква", "Warm Serif", LoraFont),
    MERRIWEATHER("merriweather", "Merriweather", "Класична антиква", "Classic Serif", MerriweatherFont),
    PLUS_JAKARTA("plus_jakarta", "Plus Jakarta Sans", "Сучасний гротеск", "Modern Sans", PlusJakartaSansFont),
    INTER("inter", "Inter", "Офісний гротеск", "Clean Sans", InterFont),
    PT_SANS("pt_sans", "PT Sans", "Кириличний гротеск", "Humanist Sans", PtSansFont),
    JETBRAINS_MONO("jetbrains_mono", "JetBrains Mono", "Код / Моноширинний", "Code Monospace", JetBrainsMonoFont),
    FIRA_CODE("fira_code", "Fira Code", "Код / Лігатури", "Developer Mono", FiraCodeFont);

    companion object {
        fun fromId(id: String?): AppFontChoice = entries.firstOrNull { it.id == id } ?: NEWSREADER
    }
}

val FolioTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = NewsreaderFont,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = NewsreaderFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 35.sp,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = NewsreaderFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 30.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = NewsreaderFont,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSansFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)
