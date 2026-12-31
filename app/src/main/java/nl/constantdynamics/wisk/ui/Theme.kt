package nl.constantdynamics.wisk.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.data.Look
import nl.constantdynamics.wisk.data.Settings

/** Facts and titles. */
val Display = FontFamily(Font(R.font.gabarito_500, FontWeight.Medium), Font(R.font.gabarito_700, FontWeight.Bold))

/** Everything else. */
val Body = FontFamily(Font(R.font.figtree_400, FontWeight.Normal), Font(R.font.figtree_600, FontWeight.SemiBold))

private val Ink = Color(0xFF17181D)
private val Night = Color(0xFF111217)

private val Light = lightColorScheme(
    primary = Color(0xFF33439F), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E5F8), onPrimaryContainer = Color(0xFF1B2766),
    secondaryContainer = Color(0xFFECEEF3), onSecondaryContainer = Ink,
    background = Color(0xFFF6F7F9), onBackground = Ink,
    surface = Color(0xFFFFFFFF), onSurface = Ink,
    surfaceVariant = Color(0xFFECEEF3), onSurfaceVariant = Color(0xFF52555F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF6F7F9),
    surfaceContainerHigh = Color(0xFFF0F1F5), surfaceContainerHighest = Color(0xFFECEEF3),
    outline = Color(0xFF7C808C), outlineVariant = Color(0xFFD9DCE4),
    error = Color(0xFFA2341F), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB7C3F6), onPrimary = Color(0xFF16205A),
    primaryContainer = Color(0xFF2B3670), onPrimaryContainer = Color(0xFFDFE4FB),
    secondaryContainer = Color(0xFF2A2D37), onSecondaryContainer = Color(0xFFECEDF2),
    background = Night, onBackground = Color(0xFFECEDF2),
    surface = Color(0xFF1B1D24), onSurface = Color(0xFFECEDF2),
    surfaceVariant = Color(0xFF2A2D37), onSurfaceVariant = Color(0xFFB2B6C3),
    surfaceContainerLowest = Night, surfaceContainerLow = Color(0xFF1B1D24), surfaceContainer = Color(0xFF1B1D24),
    surfaceContainerHigh = Color(0xFF23262F), surfaceContainerHighest = Color(0xFF2A2D37),
    outline = Color(0xFF8A8F9D), outlineVariant = Color(0xFF363A46),
    error = Color(0xFFF0A492), onError = Color(0xFF55150A),
)

/** What Material has no name for. */
data class Extra(
    val dark: Boolean,
    val right: Color,
    val rightFill: Color,
    val wrong: Color,
    val wrongFill: Color,
    /** The two steps of the bars on the progress screen: seen, and mastered. */
    val seen: Color,
    val mastered: Color,
)

private val LightExtra = Extra(false, Color(0xFF1F6B38), Color(0xFFE0F1E4), Color(0xFFA2341F), Color(0xFFFBE7E1), Color(0xFFA7B4E6), Color(0xFF33439F))
private val DarkExtra = Extra(true, Color(0xFF8FD6A3), Color(0xFF1C3A26), Color(0xFFF0A492), Color(0xFF452019), Color(0xFF4C5BA6), Color(0xFFB7C3F6))

val LocalExtra = staticCompositionLocalOf { LightExtra }
val extra: Extra @Composable get() = LocalExtra.current

private val WiskType = Typography().run {
    fun TextStyle.display(size: Int, line: Int, weight: FontWeight = FontWeight.Bold) =
        copy(fontFamily = Display, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    fun TextStyle.body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = Body, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    Typography(
        displayLarge = displayLarge.display(56, 60), displayMedium = displayMedium.display(44, 48), displaySmall = displaySmall.display(34, 39),
        headlineLarge = headlineLarge.display(31, 36), headlineMedium = headlineMedium.display(27, 32), headlineSmall = headlineSmall.display(23, 28),
        titleLarge = titleLarge.display(21, 26), titleMedium = titleMedium.display(18, 23, FontWeight.Medium), titleSmall = titleSmall.body(15, 20, FontWeight.SemiBold),
        bodyLarge = bodyLarge.body(18, 26), bodyMedium = bodyMedium.body(16, 23), bodySmall = bodySmall.body(14, 20),
        labelLarge = labelLarge.body(16, 21, FontWeight.SemiBold), labelMedium = labelMedium.body(14, 18, FontWeight.SemiBold), labelSmall = labelSmall.body(13, 17, FontWeight.SemiBold),
    )
}

private val WiskShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun WiskTheme(settings: Settings = Settings(), content: @Composable () -> Unit) {
    val dark = when (settings.look) {
        Look.SYSTEM -> isSystemInDarkTheme()
        Look.LIGHT -> false
        Look.DARK -> true
    }
    val own: ColorScheme = if (dark) Dark else Light
    val scheme = if (settings.phoneColors && Build.VERSION.SDK_INT >= 31) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else own
    CompositionLocalProvider(LocalExtra provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(scheme, WiskShapes, WiskType, content)
    }
}

/** The colour and picture of a category. White text is readable on all of them, also when it is a bit transparent. */
enum class CategoryLook(val id: String, val color: Color, @DrawableRes val icon: Int) {
    DIEREN("dieren", Color(0xFF8A5410), R.drawable.cat_dieren),
    NATUUR("natuur", Color(0xFF2B6A3C), R.drawable.cat_natuur),
    RUIMTE("ruimte", Color(0xFF3C3B94), R.drawable.cat_ruimte),
    WETENSCHAP("wetenschap", Color(0xFF0C666E), R.drawable.cat_wetenschap),
    TECHNIEK("techniek", Color(0xFF265C94), R.drawable.cat_techniek),
    LICHAAM("lichaam", Color(0xFFA33559), R.drawable.cat_lichaam),
    GESCHIEDENIS("geschiedenis", Color(0xFF6B4A3A), R.drawable.cat_geschiedenis),
    NEDERLAND("nederland", Color(0xFFA34100), R.drawable.cat_nederland),
    TAAL("taal", Color(0xFF6D3E95), R.drawable.cat_taal),
    ETEN("eten", Color(0xFFA32C2C), R.drawable.cat_eten),
    KUNST("kunst", Color(0xFF8E2C7B), R.drawable.cat_kunst),
    SPORT("sport", Color(0xFF52651A), R.drawable.cat_sport);

    /** The field a fact is on: every step away from where you started is a bit darker. */
    fun field(depth: Int, dark: Boolean): Color = lerp(color, DEEP, ((if (dark) 0.3f else 0f) + minOf(depth, 5) * 0.13f).coerceAtMost(0.8f))

    /** For the icon and small marks on the background of the app. */
    fun mark(dark: Boolean): Color = if (dark) lerp(color, Color.White, 0.5f) else color

    companion object {
        private val DEEP = Color(0xFF0D0E13)
        fun of(id: String): CategoryLook = entries.firstOrNull { it.id == id } ?: WETENSCHAP
    }
}
