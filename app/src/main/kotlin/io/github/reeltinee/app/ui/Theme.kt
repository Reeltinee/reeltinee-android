package io.github.reeltinee.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import io.github.reeltinee.app.R
import io.github.reeltinee.app.ThemeChoice

/** The brand's tokens (Branding/tokens/reeltinee.json in the iPhone app's repository): dark only, two themes. */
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
    val wordmark: Int,
)

val MidCentury = Brand(
    background = Color(0xFF102B2D), surface = Color(0xFF15484A), surfaceRaised = Color(0xFF1D5A5C),
    text = Color(0xFFF7E9DB), textMuted = Color(0xFFB6D1CE), accentText = Color(0xFFF49A85),
    action = Color(0xFFE9705C), actionText = Color(0xFF102B2D), progress = Color(0xFFF49A85),
    highlight = Color(0xFFF6B347), focus = Color(0xFFF7E9DB), live = Color(0xFFE9705C), liveText = Color(0xFF102B2D),
    wordmark = R.drawable.wordmark,
)

val Sunset = Brand(
    background = Color(0xFF201521), surface = Color(0xFF36243D), surfaceRaised = Color(0xFF4A3152),
    text = Color(0xFFF6E8D6), textMuted = Color(0xFFD5BCCF), accentText = Color(0xFFF6B347),
    action = Color(0xFFF6B347), actionText = Color(0xFF201521), progress = Color(0xFFF6B347),
    highlight = Color(0xFFF6B347), focus = Color(0xFFF6E8D6), live = Color(0xFFF6B347), liveText = Color(0xFF201521),
    wordmark = R.drawable.wordmark_sunset,
)

val LocalBrand = staticCompositionLocalOf { MidCentury }

val DmSans = FontFamily(
    Font(R.font.dmsans_regular, FontWeight.Normal),
    Font(R.font.dmsans_medium, FontWeight.Medium),
    Font(R.font.dmsans_bold, FontWeight.Bold),
)

val Barlow = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semi_bold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.ui() = copy(fontFamily = DmSans)
    fun TextStyle.display() = copy(fontFamily = Barlow, fontWeight = FontWeight.Bold)
    return base.copy(
        displayLarge = base.displayLarge.display(),
        displayMedium = base.displayMedium.display(),
        displaySmall = base.displaySmall.display(),
        headlineLarge = base.headlineLarge.display(),
        headlineMedium = base.headlineMedium.display(),
        headlineSmall = base.headlineSmall.display().copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.ui().copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.ui().copy(fontWeight = FontWeight.Medium),
        titleSmall = base.titleSmall.ui().copy(fontWeight = FontWeight.Medium),
        bodyLarge = base.bodyLarge.ui(),
        bodyMedium = base.bodyMedium.ui(),
        bodySmall = base.bodySmall.ui(),
        labelLarge = base.labelLarge.ui().copy(fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.ui().copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.ui().copy(fontWeight = FontWeight.Medium, letterSpacing = 1.sp),
    )
}

@Composable
fun ReeltineeTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val b = if (choice == ThemeChoice.Sunset) Sunset else MidCentury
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
        borderVariant = b.textMuted,
    )
    CompositionLocalProvider(LocalBrand provides b) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}
