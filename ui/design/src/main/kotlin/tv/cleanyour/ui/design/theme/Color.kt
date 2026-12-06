package tv.cleanyour.ui.design.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// DESIGN-SYSTEM 2 and 11. Dark is the default and the brand; light mirrors the roles one to one.
// Refined obsidian-indigo dark-glass palette inspired by Apple TV surfaces: deep obsidian canvas,
// crisp stepped indigo-slate elevations, luminous frosted rims, and high-contrast typography.
@Immutable
data class CytColors(
    val bg: Color, val surface1: Color, val surface2: Color, val surface3: Color,
    val rim: Color, val outline: Color, val outlineStrong: Color,
    val textPrimary: Color, val textSecondary: Color, val textTertiary: Color,
    val primary: Color, val onPrimary: Color, val primaryPressed: Color, val accent: Color,
    val glowBrand: Color, val glowTv: Color,
    val success: Color, val successContainer: Color, val onSuccessContainer: Color,
    val warning: Color, val warningContainer: Color, val onWarningContainer: Color,
    val danger: Color, val dangerFill: Color, val onDanger: Color,
    val dangerContainer: Color, val onDangerContainer: Color,
    val scrim: Color,
    // Glass recipe (DESIGN-SYSTEM 5.1): fill top and bottom, specular top, rim.
    val glassFillTop: Color, val glassFillBottom: Color, val glassSpecular: Color,
    // The springy highlight: brighter fill, a luminous rim and three outer rings.
    val highlightFillTop: Color, val highlightFillBottom: Color, val highlightSpecular: Color,
    val highlightRim: Color, val highlightRing: Color,
    // Ambient glow core alpha (28% dark, 15% light) and its mid stop.
    val glowCoreAlpha: Float, val glowMidAlpha: Float,
    val isDark: Boolean,
)

val DarkCytColors = CytColors(
    bg = Color(0xFF05060C), surface1 = Color(0xFF0D101B), surface2 = Color(0xFF161B2B),
    surface3 = Color(0xFF222940), rim = Color(0x42D6E0FF), outline = Color(0x28C8D4FF),
    outlineStrong = Color(0x6BDCE4FF), textPrimary = Color(0xFFF7F8FC),
    textSecondary = Color(0xFFB4BCD2), textTertiary = Color(0xFF8C96B0),
    primary = Color(0xFFF7F8FC), onPrimary = Color(0xFF05060C), primaryPressed = Color(0xFFDCE1F0),
    accent = Color(0xFF7E92FF),
    glowBrand = Color(0xFF5668FF), glowTv = Color(0xFF8BA4D0),
    success = Color(0xFF32D75E), successContainer = Color(0xFF0B2918),
    onSuccessContainer = Color(0xFF64E687), warning = Color(0xFFFFB84D),
    warningContainer = Color(0xFF33220A), onWarningContainer = Color(0xFFFFCB78),
    danger = Color(0xFFFF6B63), dangerFill = Color(0xFFFF453A), onDanger = Color(0xFF05060C),
    dangerContainer = Color(0xFF3B1316), onDangerContainer = Color(0xFFFF918A),
    scrim = Color(0xB303040A),
    glassFillTop = Color(0xFFDCE4FF).copy(alpha = 0.13f), glassFillBottom = Color(0xFF94A4D8).copy(alpha = 0.045f),
    glassSpecular = Color(0xFFEEF2FF).copy(alpha = 0.13f),
    highlightFillTop = Color(0xFFE4EAFF).copy(alpha = 0.21f), highlightFillBottom = Color(0xFFA0B0E8).copy(alpha = 0.08f),
    highlightSpecular = Color(0xFFF5F7FF).copy(alpha = 0.20f), highlightRim = Color(0xFFE8EEFF).copy(alpha = 0.88f),
    highlightRing = Color(0xFF9BB0FF),
    glowCoreAlpha = 0.28f, glowMidAlpha = 0.12f,
    isDark = true,
)

val LightCytColors = CytColors(
    bg = Color(0xFFF2F4F9), surface1 = Color(0xFFFFFFFF), surface2 = Color(0xFFF6F8FC),
    surface3 = Color(0xFFE4E8F2), rim = Color(0x1F141C38), outline = Color(0x17141C38),
    outlineStrong = Color(0x57141C38), textPrimary = Color(0xFF0B0E18),
    textSecondary = Color(0xFF434A5E), textTertiary = Color(0xFF596178),
    primary = Color(0xFF0B0E18), onPrimary = Color(0xFFFFFFFF), primaryPressed = Color(0xFF23293D),
    accent = Color(0xFF3B4EDB),
    glowBrand = Color(0xFF5668FF), glowTv = Color(0xFF8BA4D0),
    success = Color(0xFF157030), successContainer = Color(0xFFE3F4E8),
    onSuccessContainer = Color(0xFF0F5A26), warning = Color(0xFF8F5300),
    warningContainer = Color(0xFFFFF1DB), onWarningContainer = Color(0xFF7A4600),
    danger = Color(0xFFC01B2C), dangerFill = Color(0xFFC01B2C), onDanger = Color(0xFFFFFFFF),
    dangerContainer = Color(0xFFFDE7E9), onDangerContainer = Color(0xFFA3121F),
    scrim = Color(0x66060812),
    glassFillTop = Color.White.copy(alpha = 0.78f), glassFillBottom = Color(0xFFF4F7FF).copy(alpha = 0.60f),
    glassSpecular = Color.White.copy(alpha = 0.58f),
    highlightFillTop = Color.White.copy(alpha = 0.96f), highlightFillBottom = Color(0xFFF2F5FF).copy(alpha = 0.84f),
    highlightSpecular = Color.White.copy(alpha = 0.68f), highlightRim = Color(0xFF141C38).copy(alpha = 0.58f),
    highlightRing = Color(0xFF3B4EDB),
    glowCoreAlpha = 0.15f, glowMidAlpha = 0.07f,
    isDark = false,
)

// Stock Material 3 components inherit the brand without wrappers (DESIGN-SYSTEM 11).
fun CytColors.toM3(): ColorScheme = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = primary, onPrimary = onPrimary, background = bg, onBackground = textPrimary,
    surface = bg, onSurface = textPrimary, onSurfaceVariant = textSecondary,
    surfaceContainerLowest = bg, surfaceContainerLow = surface1, surfaceContainer = surface2,
    surfaceContainerHigh = surface3, surfaceContainerHighest = surface3,
    surfaceVariant = surface3, inverseSurface = surface3, inverseOnSurface = textPrimary,
    outline = outlineStrong, outlineVariant = outline, error = danger,
    errorContainer = dangerContainer, onErrorContainer = onDangerContainer,
    secondary = accent, onSecondary = onPrimary, tertiary = accent, scrim = scrim,
    primaryContainer = surface3, onPrimaryContainer = textPrimary,
    secondaryContainer = surface3, onSecondaryContainer = textPrimary,
)
