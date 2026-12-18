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

// Pure AMOLED foundation + Multi-Neon Liquid Glass palette
val AmoledBlack = Color(0xFF000000)
val GlassDarkSurface = Color(0xFF0A0E12)
val GlassElevated = Color(0xFF10161F)

// Section-coded multi-neon accents
val Neon = Color(0xFF39FF14)         // Boost primary green
val Mint = Color(0xFF00E676)         // Boost secondary mint
val NeonCyan = Color(0xFF00E5FF)     // aSHELL & telemetry cyan
val ElectricBlue = Color(0xFF2979FF) // aSHELL secondary electric blue
val NeonPurple = Color(0xFFB366FF)   // Module Manager purple
val NeonMagenta = Color(0xFFFF2EF5)  // Module Manager magenta
val NeonPink = Color(0xFFFF2E88)     // Logs & highlight pink
val NeonOrange = Color(0xFFFF7A00)   // Tools & Device orange
val NeonYellow = Color(0xFFFFD600)   // Highlights & badges yellow

val Danger = Color(0xFFFF3B30)
val Amber = Color(0xFFFFB020)
val Dim = Color(0xFF9AA7B2)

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
