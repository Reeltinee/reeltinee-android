package io.github.reeltinee.app.ui

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import io.github.reeltinee.app.R
import io.github.reeltinee.app.ThemeChoice
import io.github.reeltinee.app.contrast

/**
 * The brand's tokens (tokens/reeltinee.json): dark only, three themes with their own ground and
 * seven tile colors.
 */
@Immutable
data class Brand(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val text: Color,
    val textMuted: Color,
    val accentText: Color,
    val action: Color,
    val actionText: Color,
    val progress: Color,
    val highlight: Color,
    val focus: Color,
    val live: Color,
    val liveText: Color,
    val tileLive: Color,
    val tileContinue: Color,
    val tileSuggestions: Color,
    val tileMovies: Color,
    val tileShows: Color,
    val tileSaved: Color,
    val tileSearch: Color,
    val tileSearchText: Color,
    val guideNow: Color,
    val wordmark: Int,
    val highContrast: Boolean = false,
)

/** Secondary labels on flat place colors, including the lighter Saved ground. */
internal val Brand.placeSecondary: Color get() = if (highContrast) text else text.copy(alpha = 0.9f)

val ColorTiles = Brand(
    background = Color(0xFF17140F),
    surface = Color(0xFF2B2720),
    surfaceRaised = Color(0xFF3A352C),
    text = Color(0xFFF8ECDD),
    textMuted = Color(0xFFD9CBB8),
    accentText = Color(0xFFF8ECDD),
    action = Color(0xFFF8ECDD),
    actionText = Color(0xFF17140F),
    progress = Color(0xFFF8ECDD),
    highlight = Color(0xFFF6B347),
    focus = Color(0xFFF8ECDD),
    live = Color(0xFFC03A2A),
    liveText = Color(0xFFF8ECDD),
    tileLive = Color(0xFFC03A2A),
    tileContinue = Color(0xFF5B2C4C),
    tileSuggestions = Color(0xFF294A85),
    tileMovies = Color(0xFF8D2F22),
    tileShows = Color(0xFF1C584B),
    tileSaved = Color(0xFF835210),
    tileSearch = Color(0xFFF8ECDD),
    tileSearchText = Color(0xFF17140F),
    guideNow = Color(0xFF24594E),
    wordmark = R.drawable.wordmark,
)

val MidCentury = Brand(
    background = Color(0xFF102B2D),
    surface = Color(0xFF15484A),
    surfaceRaised = Color(0xFF1D5A5C),
    text = Color(0xFFF7E9DB),
    textMuted = Color(0xFFB6D1CE),
    accentText = Color(0xFFF49A85),
    action = Color(0xFFE9705C),
    actionText = Color(0xFF102B2D),
    progress = Color(0xFFF49A85),
    highlight = Color(0xFFF6B347),
    focus = Color(0xFFF7E9DB),
    live = Color(0xFFE9705C),
    liveText = Color(0xFF102B2D),
    tileLive = Color(0xFFB23A2C),
    tileContinue = Color(0xFF5A2A6C),
    tileSuggestions = Color(0xFF1F4A7C),
    tileMovies = Color(0xFF8A3527),
    tileShows = Color(0xFF1D5A5C),
    tileSaved = Color(0xFF7A4F12),
    tileSearch = Color(0xFFF7E9DB),
    tileSearchText = Color(0xFF102B2D),
    guideNow = Color(0xFF1D5A5C),
    wordmark = R.drawable.wordmark,
)

val Sunset = Brand(
    background = Color(0xFF201521),
    surface = Color(0xFF36243D),
    surfaceRaised = Color(0xFF4A3152),
    text = Color(0xFFF6E8D6),
    textMuted = Color(0xFFD5BCCF),
    accentText = Color(0xFFF6B347),
    action = Color(0xFFF6B347),
    actionText = Color(0xFF201521),
    progress = Color(0xFFF6B347),
    highlight = Color(0xFFF6B347),
    focus = Color(0xFFF6E8D6),
    live = Color(0xFFF6B347),
    liveText = Color(0xFF201521),
    tileLive = Color(0xFFA8384A),
    tileContinue = Color(0xFF5A2A6C),
    tileSuggestions = Color(0xFF34427E),
    tileMovies = Color(0xFF8C2F45),
    tileShows = Color(0xFF2A5650),
    tileSaved = Color(0xFF85500F),
    tileSearch = Color(0xFFF6E8D6),
    tileSearchText = Color(0xFF201521),
    guideNow = Color(0xFF2A5650),
    wordmark = R.drawable.wordmark_sunset,
)

/** Shape and focus tokens from tokens/reeltinee.json (TV plan values at 2 px/dp). */
object DesignTokens {
    val tileRadiusTv = 12.dp
    val tileRadiusPhone = 20.dp
    val pictureRadiusTv = 6.dp
    val pictureRadiusPhone = 9.dp
    val buttonRadiusTv = 9.dp
    val buttonRadiusPhone = 14.dp
    val focusRingWidthTv = 3.dp
    val focusRingGapTv = 3.5.dp
}

val LocalBrand = staticCompositionLocalOf { ColorTiles }

/**
 * Darkens [background] toward black (or lightens it toward white when [foreground] is dark) until
 * [foreground] on it reaches [minRatio] WCAG contrast.
 */
fun adjustForContrast(background: Color, foreground: Color, minRatio: Double = 7.0): Color {
    val fgArgb = foreground.toArgb().toLong() and 0xFFFFFFFFL
    val bgArgb = background.toArgb().toLong() and 0xFFFFFFFFL
    if (contrast(fgArgb, bgArgb) >= minRatio) return background
    // Pick the direction that moves away from the foreground's luminance.
    val towardBlack = contrast(fgArgb, 0xFF000000L) >= contrast(fgArgb, 0xFFFFFFFFL)
    val target = if (towardBlack) Color.Black else Color.White
    var lo = 0f
    var hi = 1f
    repeat(20) {
        val mid = (lo + hi) / 2f
        val candidate = lerp(background, target, mid)
        val candArgb = candidate.toArgb().toLong() and 0xFFFFFFFFL
        if (contrast(fgArgb, candArgb) >= minRatio) hi = mid else lo = mid
    }
    return lerp(background, target, hi)
}

/**
 * High-contrast variant of any palette: lifts secondary text to full primary contrast and adjusts
 * surfaces, tiles, and buttons so every text pair reaches at least 7:1 (WCAG AAA).
 */
fun Brand.withHighContrast(): Brand {
    val raised = adjustForContrast(surfaceRaised, text, 7.0)
    val accent = if (contrast(accentText.toArgb().toLong() and 0xFFFFFFFFL, surface.toArgb().toLong() and 0xFFFFFFFFL) >= 7.0) {
        accentText
    } else {
        text
    }
    return copy(
        surfaceRaised = raised,
        textMuted = text,
        accentText = accent,
        action = adjustForContrast(action, actionText, 7.0),
        live = adjustForContrast(live, liveText, 7.0),
        tileLive = adjustForContrast(tileLive, text, 7.0),
        tileContinue = adjustForContrast(tileContinue, text, 7.0),
        tileSuggestions = adjustForContrast(tileSuggestions, text, 7.0),
        tileMovies = adjustForContrast(tileMovies, text, 7.0),
        tileShows = adjustForContrast(tileShows, text, 7.0),
        tileSaved = adjustForContrast(tileSaved, text, 7.0),
        guideNow = adjustForContrast(guideNow, text, 7.0),
        highContrast = true,
    )
}

fun brandFor(choice: ThemeChoice, highContrast: Boolean = false): Brand {
    val base = when (choice) {
        ThemeChoice.ColorTiles -> ColorTiles
        ThemeChoice.MidCentury -> MidCentury
        ThemeChoice.Sunset -> Sunset
    }
    return if (highContrast) base.withHighContrast() else base
}

/** Whether the device asks for increased contrast (Android 14+ contrast level or accessibility high-contrast text). */
fun isHighContrast(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34) {
        val level = runCatching { context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f }.getOrDefault(0f)
        if (level >= 0.5f) return true
    }
    return runCatching {
        Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
    }.getOrDefault(false)
}

val Bricolage = FontFamily(
    Font(R.font.bricolage_grotesque_medium, FontWeight.Normal),
    Font(R.font.bricolage_grotesque_medium, FontWeight.Medium),
    Font(R.font.bricolage_grotesque_semi_bold, FontWeight.SemiBold),
    Font(R.font.bricolage_grotesque_bold, FontWeight.Bold),
)

val BricolageDisplay = FontFamily(
    Font(R.font.bricolage_grotesque_display, FontWeight.Normal),
    Font(R.font.bricolage_grotesque_display, FontWeight.Medium),
    Font(R.font.bricolage_grotesque_display, FontWeight.SemiBold),
    Font(R.font.bricolage_grotesque_display, FontWeight.Bold),
)

// Search has a light surface in every palette, including high contrast.
internal val Brand.searchSecondaryText: Color get() = tileSearchText.copy(alpha = if (highContrast) 1f else 0.76f)
internal val Brand.searchChip: Color get() = tileSearchText.copy(alpha = 0.09f)

// Use the same selection highlight on ink and cream so selected text stays legible on both.
internal val Brand.fieldSelection: TextSelectionColors
    get() = TextSelectionColors(
        handleColor = Color(0xFF4086C7),
        backgroundColor = Color(0xFF4086C7).copy(alpha = if (highContrast) 0.18f else 0.38f),
    )

internal fun typography(): Typography {
    val base = Typography()
    fun TextStyle.ui(weight: FontWeight = FontWeight.Medium) =
        copy(fontFamily = Bricolage, fontWeight = weight, letterSpacing = 0.sp)
    fun TextStyle.display() =
        copy(fontFamily = BricolageDisplay, fontWeight = FontWeight.Bold, letterSpacing = (-0.015).em)
    return base.copy(
        displayLarge = base.displayLarge.display(),
        displayMedium = base.displayMedium.display(),
        displaySmall = base.displaySmall.display(),
        headlineLarge = base.headlineLarge.display(),
        headlineMedium = base.headlineMedium.display(),
        headlineSmall = base.headlineSmall.display(),
        titleLarge = base.titleLarge.ui(FontWeight.Bold),
        titleMedium = base.titleMedium.ui(FontWeight.SemiBold),
        titleSmall = base.titleSmall.ui(FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.ui(FontWeight.Medium),
        bodyMedium = base.bodyMedium.ui(FontWeight.Medium),
        bodySmall = base.bodySmall.ui(FontWeight.Medium),
        labelLarge = base.labelLarge.ui(FontWeight.Bold),
        labelMedium = base.labelMedium.ui(FontWeight.SemiBold),
        labelSmall = base.labelSmall.ui(FontWeight.SemiBold),
    )
}

@Composable
fun ReeltineeTheme(choice: ThemeChoice, highContrast: Boolean = isHighContrast(LocalContext.current), content: @Composable () -> Unit) {
    val b = brandFor(choice, highContrast)
    val typ = typography()
    val scheme = darkColorScheme(
        primary = b.action,
        onPrimary = b.actionText,
        secondary = b.accentText,
        onSecondary = b.background,
        background = b.background,
        onBackground = b.text,
        surface = b.surface,
        onSurface = b.text,
        surfaceVariant = b.surfaceRaised,
        onSurfaceVariant = b.textMuted,
        inverseSurface = b.focus,
        inverseOnSurface = b.background,
        border = b.focus,
        borderVariant = if (b.highContrast) b.focus else b.textMuted,
    )
    CompositionLocalProvider(LocalBrand provides b) {
        MaterialTheme(colorScheme = scheme, typography = typ) {
            CompositionLocalProvider(LocalTextSelectionColors provides b.fieldSelection) {
                ProvideTextStyle(typ.bodyLarge, content = content)
            }
        }
    }
}
