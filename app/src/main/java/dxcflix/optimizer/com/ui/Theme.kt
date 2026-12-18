package dxcflix.optimizer.com.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dxcflix.optimizer.com.R

// Pure AMOLED foundation + Vivid Neon iOS 27 Smoked Glass palette
val AmoledBlack = Color(0xFF000000)
val GlassDarkSurface = Color(0xFF06090F)
val GlassElevated = Color(0xFF0C111B)

// Ultra-vivid section-coded neon accents engineered to pop on pure AMOLED black
val Neon = Color(0xFF39FF14)         // Electric Boost lime-green
val Mint = Color(0xFF00F280)         // Radiant emerald mint
val NeonCyan = Color(0xFF00F0FF)     // Ice telemetry cyan
val ElectricBlue = Color(0xFF3B82FF) // Vivid electric cobalt
val NeonPurple = Color(0xFFC06BFF)   // Luminous cyber violet
val NeonMagenta = Color(0xFFFF3DF5)  // Electric magenta
val NeonPink = Color(0xFFFF2E93)     // Vivid neon rose
val NeonOrange = Color(0xFFFF8811)   // Radiant solar orange
val NeonYellow = Color(0xFFFFE11A)   // Brilliant electric gold

val Danger = Color(0xFFFF3B30)
val Amber = Color(0xFFFFB020)
val Dim = Color(0xFF8C9AAD)

val SpaceGroteskFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

private val DxcTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = SpaceGroteskFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private val DxcDarkColors = darkColorScheme(
    primary = Neon,
    onPrimary = Color.Black,
    secondary = NeonCyan,
    onSecondary = Color.Black,
    tertiary = NeonPurple,
    background = AmoledBlack,
    onBackground = Color.White,
    surface = GlassDarkSurface,
    onSurface = Color.White,
    surfaceVariant = GlassElevated,
    onSurfaceVariant = Dim,
    error = Danger,
    onError = Color.White
)

@Composable
fun DxcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DxcDarkColors,
        typography = DxcTypography,
        content = content
    )
}
