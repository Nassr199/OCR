package com.abdulrahman.hardsubocr.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** 3.0.26: light or dark as the phone is, or always one of them. */
enum class ThemeMode(val title: String) { SYSTEM("النظام"), LIGHT("فاتح"), DARK("داكن") }

/**
 * 3.0.26: the app's looks. Each is a whole palette, light and dark, built the way Material builds one:
 * a primary for what is chosen and acted on, a secondary that answers it, tinted neutrals for the
 * surfaces (the glass takes its tint from them), and the two colours the background glows with.
 * Status colours (ready, running, failed) stay the same in every look: they carry meaning.
 */
enum class Design(val title: String, val note: String) {
    // 3.0.29: the default — neutral graphite with a cool blue, as iOS and Pixel are
    GRAPHITE("جرافيت", "محايد: رمادي وأزرق"),
    EMERALD("زمرّد", "الأول: فيروزي وعنبري"),
    SAPPHIRE("ياقوت", "أزرق عميق ومرجاني"),
    SAND("رمل", "دافئ: ذهبي رملي وزيتوني"),
    DUSK("شفق", "بنفسجي ووردي هادئ");

    fun scheme(dark: Boolean): ColorScheme = if (dark) darkOf(this) else lightOf(this)

    /** The tile behind the app's mark in the header (always dark: the mark is light). */
    fun logo(): Pair<Color, Color> = when (this) {
        GRAPHITE -> Color(0xFF2B3A55) to Color(0xFF0E1320)
        EMERALD -> Color(0xFF0B4F4A) to Color(0xFF07201E)
        SAPPHIRE -> Color(0xFF1C3F86) to Color(0xFF0B1630)
        SAND -> Color(0xFF6B4A22) to Color(0xFF2A1C0D)
        DUSK -> Color(0xFF4B3A8C) to Color(0xFF1C1534)
    }
}

/** The look in use, read by [AppTheme]; set from the settings at start and from the appearance page. */
/** 3.0.39: how clear the glass of the bar is: the liquid-glass kit's tint (how much of it covers the page) and frost. */
enum class GlassClarity(val title: String, val note: String, val tint: Float, val frost: Float, val rim: Float = 0f) {
    CLEAR("صافٍ", "الصفحة تحته واضحة، والزجاج يحني حوافها", 0.45f, 0f),
    // 3.0.54: the page under it is softened (its colours pass, its letters no longer mix with the labels)
    BALANCED("متوازن", "تمر ألوان الصفحة تحته وتنحني عند حوافه، ولا تختلط حروفها بأسماء الأقسام", 0.6f, 5f, 0.8f),
    FROSTED("ضبابي", "الصفحة تحته مغبّشة، فتقرأ الشريط فوق أي شيء", 0.6f, 10f)
}

/** 3.0.39: the glow behind every page, in the look's own colours. */
enum class Aura(val title: String) {
    NONE("بلا"), SOFT("هادئة"), VIVID("متوهجة")
}

object Appearance {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    var design by mutableStateOf(Design.GRAPHITE)
    /** 3.0.29: the dark is the night's true black (OLED): black page, near-black cards, the look's colours kept. */
    var black by mutableStateOf(false)
    /** 3.0.39: how clear the glass of the bar and the rail is. */
    var clarity by mutableStateOf(GlassClarity.BALANCED)
    /** 3.0.39: the light a finger lets into the glass (the kit's GLOW and LIGHT). */
    var touchLight by mutableStateOf(true)
    /** 3.0.39: the glow of the look's colours behind every page. */
    var aura by mutableStateOf(Aura.SOFT)

    /** The colours in use: the look, light or dark, and black when the dark is the night's. */
    fun scheme(dark: Boolean): ColorScheme = design.scheme(dark).let { if (dark && black) night(it) else it }

    fun dark(system: Boolean): Boolean = when (mode) {
        ThemeMode.SYSTEM -> system
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}

private fun darkOf(d: Design): ColorScheme = when (d) {
    Design.GRAPHITE -> darkColorScheme(
        primary = Color(0xFF8AB4FF), onPrimary = Color(0xFF002F66), primaryContainer = Color(0xFF1F3A66), onPrimaryContainer = Color(0xFFD6E3FF),
        secondary = Color(0xFF7CD4F5), onSecondary = Color(0xFF003548), secondaryContainer = Color(0xFF164D63), onSecondaryContainer = Color(0xFFC2E8FF),
        tertiary = Color(0xFFC7B8FF),
        background = Color(0xFF111214), onBackground = Color(0xFFE4E5E8), surface = Color(0xFF111214), onSurface = Color(0xFFE4E5E8),
        surfaceVariant = Color(0xFF26282C), onSurfaceVariant = Color(0xFFC3C6CD),
        surfaceContainerLowest = Color(0xFF0B0C0E), surfaceContainerLow = Color(0xFF17181B), surfaceContainer = Color(0xFF1C1D21),
        surfaceContainerHigh = Color(0xFF24262A), surfaceContainerHighest = Color(0xFF2E3035),
        outline = Color(0xFF8D9199), outlineVariant = Color(0xFF42454B),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    )
    Design.EMERALD -> darkColorScheme(
        primary = Teal, onPrimary = Color(0xFF00201C), primaryContainer = Color(0xFF0B4F4A), onPrimaryContainer = Color(0xFFB8F2E9),
        secondary = Amber, onSecondary = Color(0xFF2B1D00), secondaryContainer = Color(0xFF4A3A10), onSecondaryContainer = Color(0xFFFFE1A6),
        tertiary = Color(0xFF9CCBFF),
        background = Color(0xFF0F1716), onBackground = Color(0xFFE1EAE8), surface = Color(0xFF0F1716), onSurface = Color(0xFFE1EAE8),
        surfaceVariant = Color(0xFF1F2B29), onSurfaceVariant = Color(0xFFBCCAC7),
        surfaceContainerLowest = Color(0xFF0A1110), surfaceContainerLow = Color(0xFF151F1E), surfaceContainer = Color(0xFF192423),
        surfaceContainerHigh = Color(0xFF212E2C), surfaceContainerHighest = Color(0xFF2B3836),
        outline = Color(0xFF879492), outlineVariant = Color(0xFF3D4947),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    )
    Design.SAPPHIRE -> darkColorScheme(
        primary = Color(0xFF9DBDFF), onPrimary = Color(0xFF002E6B), primaryContainer = Color(0xFF1C3F86), onPrimaryContainer = Color(0xFFD8E2FF),
        secondary = Color(0xFFFFB4A1), onSecondary = Color(0xFF561F10), secondaryContainer = Color(0xFF6E3324), onSecondaryContainer = Color(0xFFFFDBD1),
        tertiary = Color(0xFF8BD0EF),
        background = Color(0xFF0E131E), onBackground = Color(0xFFE0E4EF), surface = Color(0xFF0E131E), onSurface = Color(0xFFE0E4EF),
        surfaceVariant = Color(0xFF1E2636), onSurfaceVariant = Color(0xFFBFC6D8),
        surfaceContainerLowest = Color(0xFF090D16), surfaceContainerLow = Color(0xFF141A27), surfaceContainer = Color(0xFF18202E),
        surfaceContainerHigh = Color(0xFF212A3A), surfaceContainerHighest = Color(0xFF2B3446),
        outline = Color(0xFF8990A2), outlineVariant = Color(0xFF3C4456),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    )
    Design.SAND -> darkColorScheme(
        primary = Color(0xFFE8BF86), onPrimary = Color(0xFF432C05), primaryContainer = Color(0xFF6B4A22), onPrimaryContainer = Color(0xFFFFDDB4),
        secondary = Color(0xFFB4CF9A), onSecondary = Color(0xFF213610), secondaryContainer = Color(0xFF3A4E2A), onSecondaryContainer = Color(0xFFD0EBB4),
        tertiary = Color(0xFFF0B8A0),
        background = Color(0xFF16120E), onBackground = Color(0xFFEDE1D5), surface = Color(0xFF16120E), onSurface = Color(0xFFEDE1D5),
        surfaceVariant = Color(0xFF2A231C), onSurfaceVariant = Color(0xFFD5C4B2),
        surfaceContainerLowest = Color(0xFF100D09), surfaceContainerLow = Color(0xFF1E1914), surfaceContainer = Color(0xFF231D17),
        surfaceContainerHigh = Color(0xFF2D261F), surfaceContainerHighest = Color(0xFF383029),
        outline = Color(0xFF9E8E7C), outlineVariant = Color(0xFF4F4538),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    )
    Design.DUSK -> darkColorScheme(
        primary = Color(0xFFCBB8FF), onPrimary = Color(0xFF33206E), primaryContainer = Color(0xFF4B3A8C), onPrimaryContainer = Color(0xFFE8DDFF),
        secondary = Color(0xFFFFB0CB), onSecondary = Color(0xFF5E1134), secondaryContainer = Color(0xFF7B2A4B), onSecondaryContainer = Color(0xFFFFD9E3),
        tertiary = Color(0xFF9FD3E8),
        background = Color(0xFF13111C), onBackground = Color(0xFFE6E0F0), surface = Color(0xFF13111C), onSurface = Color(0xFFE6E0F0),
        surfaceVariant = Color(0xFF241F33), onSurfaceVariant = Color(0xFFCAC3DA),
        surfaceContainerLowest = Color(0xFF0D0B14), surfaceContainerLow = Color(0xFF1A1725), surfaceContainer = Color(0xFF1E1B2B),
        surfaceContainerHigh = Color(0xFF282436), surfaceContainerHighest = Color(0xFF332E42),
        outline = Color(0xFF938CA4), outlineVariant = Color(0xFF48425A),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6)
    )
}

private fun lightOf(d: Design): ColorScheme = when (d) {
    Design.GRAPHITE -> lightColorScheme(
        primary = Color(0xFF1F5FD1), onPrimary = Color.White, primaryContainer = Color(0xFFDCE6FF), onPrimaryContainer = Color(0xFF001A41),
        secondary = Color(0xFF006782), onSecondary = Color.White, secondaryContainer = Color(0xFFC2E8FF), onSecondaryContainer = Color(0xFF001F2A),
        tertiary = Color(0xFF6750A4),
        background = Color(0xFFF6F7F9), onBackground = Color(0xFF1A1C1F), surface = Color(0xFFF6F7F9), onSurface = Color(0xFF1A1C1F),
        surfaceVariant = Color(0xFFE0E2E8), onSurfaceVariant = Color(0xFF44474E),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F1F4), surfaceContainer = Color(0xFFEAEBEF),
        surfaceContainerHigh = Color(0xFFE4E6EA), surfaceContainerHighest = Color(0xFFDEE0E5),
        outline = Color(0xFF74777F), outlineVariant = Color(0xFFC4C6CF)
    )
    Design.EMERALD -> lightColorScheme(
        primary = Color(0xFF006B62), onPrimary = Color.White, primaryContainer = Color(0xFF9FF2E5), onPrimaryContainer = Color(0xFF00201C),
        secondary = Color(0xFF7D5700), onSecondary = Color.White, secondaryContainer = Color(0xFFFFDEA8), onSecondaryContainer = Color(0xFF271900),
        tertiary = Color(0xFF2F628C),
        background = Color(0xFFF4FBF9), onBackground = Color(0xFF161D1C), surface = Color(0xFFF4FBF9), onSurface = Color(0xFF161D1C),
        surfaceVariant = Color(0xFFDAE5E2), onSurfaceVariant = Color(0xFF3F4947),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF5F3), surfaceContainer = Color(0xFFE8EFED),
        surfaceContainerHigh = Color(0xFFE3EAE8), surfaceContainerHighest = Color(0xFFDDE4E2),
        outline = Color(0xFF6F7977), outlineVariant = Color(0xFFBEC9C6)
    )
    Design.SAPPHIRE -> lightColorScheme(
        primary = Color(0xFF2556C2), onPrimary = Color.White, primaryContainer = Color(0xFFD8E2FF), onPrimaryContainer = Color(0xFF001A43),
        secondary = Color(0xFF9A4A35), onSecondary = Color.White, secondaryContainer = Color(0xFFFFDBD1), onSecondaryContainer = Color(0xFF3B0A01),
        tertiary = Color(0xFF00658A),
        background = Color(0xFFF6F8FD), onBackground = Color(0xFF181C24), surface = Color(0xFFF6F8FD), onSurface = Color(0xFF181C24),
        surfaceVariant = Color(0xFFDDE2EE), onSurfaceVariant = Color(0xFF424857),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEFF2FA), surfaceContainer = Color(0xFFE9EDF6),
        surfaceContainerHigh = Color(0xFFE3E7F1), surfaceContainerHighest = Color(0xFFDDE2EC),
        outline = Color(0xFF727889), outlineVariant = Color(0xFFC2C7D6)
    )
    Design.SAND -> lightColorScheme(
        primary = Color(0xFF835416), onPrimary = Color.White, primaryContainer = Color(0xFFFFDDB4), onPrimaryContainer = Color(0xFF2A1700),
        secondary = Color(0xFF4D6A36), onSecondary = Color.White, secondaryContainer = Color(0xFFCFEBB2), onSecondaryContainer = Color(0xFF0E2000),
        tertiary = Color(0xFF8E4D35),
        background = Color(0xFFFBF7F1), onBackground = Color(0xFF201B15), surface = Color(0xFFFBF7F1), onSurface = Color(0xFF201B15),
        surfaceVariant = Color(0xFFEEE2D4), onSurfaceVariant = Color(0xFF4F4539),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F0E8), surfaceContainer = Color(0xFFF1EAE1),
        surfaceContainerHigh = Color(0xFFEBE4DA), surfaceContainerHighest = Color(0xFFE5DED4),
        outline = Color(0xFF817567), outlineVariant = Color(0xFFD3C5B4)
    )
    Design.DUSK -> lightColorScheme(
        primary = Color(0xFF6650B8), onPrimary = Color.White, primaryContainer = Color(0xFFE8DDFF), onPrimaryContainer = Color(0xFF210A5F),
        secondary = Color(0xFF9A3C62), onSecondary = Color.White, secondaryContainer = Color(0xFFFFD9E3), onSecondaryContainer = Color(0xFF3E001E),
        tertiary = Color(0xFF00677F),
        background = Color(0xFFF9F7FD), onBackground = Color(0xFF1C1A23), surface = Color(0xFFF9F7FD), onSurface = Color(0xFF1C1A23),
        surfaceVariant = Color(0xFFE5DFF0), onSurfaceVariant = Color(0xFF48445A),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F0F9), surfaceContainer = Color(0xFFEDEAF4),
        surfaceContainerHigh = Color(0xFFE7E4EF), surfaceContainerHighest = Color(0xFFE1DEEA),
        outline = Color(0xFF79748A), outlineVariant = Color(0xFFCAC4D8)
    )
}

/**
 * 3.0.29: the night (OLED) version of a dark scheme: the page pure black (a black pixel is off on an
 * OLED screen), the cards and fields a step above it in neutral near-blacks, the outlines quieter; the
 * look's own colours (what is chosen, its accents) unchanged.
 */
fun night(c: ColorScheme): ColorScheme = c.copy(
    background = Color.Black, surface = Color.Black,
    surfaceVariant = Color(0xFF17171A),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF09090A), surfaceContainer = Color(0xFF0F0F11),
    surfaceContainerHigh = Color(0xFF161618), surfaceContainerHighest = Color(0xFF1E1E21),
    outlineVariant = Color(0xFF2C2C30)
)
