package com.lesonos.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import java.util.Calendar

enum class SeasonKind(val label: String) {
    DEFAULT("Стоковая (Неон)"),
    NEW_YEAR("Новый год ❄"),
    WINTER("Зима ❄"),
    SPRING("Весна 🌸"),
    AUTUMN("Осень 🍂"),
    HALLOWEEN("Хэллоуин 🎃")
}

data class LesonPalette(
    val season: SeasonKind,
    val primary: Color,
    val primaryHover: Color,
    val accent: Color,
    val accent2: Color,
    val success: Color = Color(0xFF00E676),
    val danger: Color = Color(0xFFFF5252),
    val bg: Color = Color(0xFF050505),
    val bgElevated: Color = Color(0xFF0D0D10),
    val card: Color = Color(0xCC141418),
    val cardSolid: Color = Color(0xFF14141A),
    val glass: Color = Color(0x0DFFFFFF),
    val border: Color = Color(0x18FFFFFF),
    val text: Color = Color(0xFFFFFFFF),
    val textDim: Color = Color(0xFFA1A1AA),
    val textMute: Color = Color(0xFF71717A),
    val particleColors: List<Color> = emptyList()
) {
    val borderPrimary: Color get() = primary.copy(alpha = 0.42f)
}

object LesonSeasonalTheme {

    /**
     * Exact date matching with leson-os.online and PC LesonOS-Launcher v1.0.5:
     * - Dec 18 .. Jan 14 -> New Year
     * - Dec 1 .. Feb 29  -> Winter
     * - Mar 1 .. May 31  -> Spring
     * - Jun 1 .. Aug 31  -> DEFAULT (stock orange! NO separate summer theme)
     * - Oct 20 .. Oct 31 -> Halloween
     * - Sep 1 .. Nov 30  -> Autumn
     */
    fun detectSeason(calendar: Calendar = Calendar.getInstance()): SeasonKind {
        val m = calendar.get(Calendar.MONTH) + 1
        val d = calendar.get(Calendar.DAY_OF_MONTH)
        return when {
            (m == 12 && d >= 18) || (m == 1 && d <= 14) -> SeasonKind.NEW_YEAR
            m == 12 || m == 1 || m == 2 -> SeasonKind.WINTER
            m in 3..5 -> SeasonKind.SPRING
            m in 6..8 -> SeasonKind.DEFAULT // Summer = stock orange theme!
            m == 10 && d >= 20 -> SeasonKind.HALLOWEEN
            m in 9..11 -> SeasonKind.AUTUMN
            else -> SeasonKind.DEFAULT
        }
    }

    fun paletteFor(season: SeasonKind): LesonPalette = when (season) {
        SeasonKind.DEFAULT -> LesonPalette(
            season = season,
            primary = Color(0xFFFF9800),
            primaryHover = Color(0xFFFFB74D),
            accent = Color(0xFF00E5FF),
            accent2 = Color(0xFFB388FF),
            particleColors = emptyList()
        )
        SeasonKind.NEW_YEAR -> LesonPalette(
            season = season,
            primary = Color(0xFF38BDF8),
            primaryHover = Color(0xFF7DD3FC),
            accent = Color(0xFFFBBF24),
            accent2 = Color(0xFFB388FF),
            particleColors = listOf(Color(0xFFFFFFFF), Color(0xFFE0F2FE), Color(0xFFFDE68A))
        )
        SeasonKind.WINTER -> LesonPalette(
            season = season,
            primary = Color(0xFF38BDF8),
            primaryHover = Color(0xFF7DD3FC),
            accent = Color(0xFFE0F2FE),
            accent2 = Color(0xFF818CF8),
            particleColors = listOf(Color(0xFFFFFFFF), Color(0xFFE0F2FE), Color(0xFFBAE6FD))
        )
        SeasonKind.SPRING -> LesonPalette(
            season = season,
            primary = Color(0xFF34D399),
            primaryHover = Color(0xFF6EE7B7),
            accent = Color(0xFFF472B6),
            accent2 = Color(0xFFA78BFA),
            particleColors = listOf(Color(0xFFF9A8D4), Color(0xFFFBCFE8), Color(0xFF6EE7B7))
        )
        SeasonKind.AUTUMN -> LesonPalette(
            season = season,
            primary = Color(0xFFF97316),
            primaryHover = Color(0xFFFB923C),
            accent = Color(0xFFFBBF24),
            accent2 = Color(0xFFD97706),
            particleColors = listOf(Color(0xFFFB923C), Color(0xFFF59E0B), Color(0xFFFBBF24))
        )
        SeasonKind.HALLOWEEN -> LesonPalette(
            season = season,
            primary = Color(0xFFF97316),
            primaryHover = Color(0xFFFB923C),
            accent = Color(0xFFA855F7),
            accent2 = Color(0xFF7C3AED),
            particleColors = listOf(Color(0xFFFB923C), Color(0xFFA855F7), Color(0xFFF59E0B))
        )
    }

    fun currentPalette(): LesonPalette = paletteFor(detectSeason())
}

val LocalLesonPalette = staticCompositionLocalOf { LesonSeasonalTheme.currentPalette() }

@Composable
fun LesonOSTheme(
    palette: LesonPalette = LesonSeasonalTheme.currentPalette(),
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = palette.primary,
        onPrimary = Color.Black,
        secondary = palette.accent,
        onSecondary = Color.Black,
        tertiary = palette.accent2,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.bgElevated,
        onSurface = palette.text,
        surfaceVariant = palette.cardSolid,
        onSurfaceVariant = palette.textDim,
        error = palette.danger,
        outline = palette.border
    )

    CompositionLocalProvider(LocalLesonPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}
