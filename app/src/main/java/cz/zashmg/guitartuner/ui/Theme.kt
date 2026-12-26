package cz.zashmg.guitartuner.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val InTuneColor = Color(0xFF5BD68A)
val CloseColor = Color(0xFFF2C14E)
val OffColor = Color(0xFFF2745F)

private val Colors = darkColorScheme(
    primary = InTuneColor,
    onPrimary = Color(0xFF08210F),
    secondaryContainer = Color(0xFF2C5C40),
    onSecondaryContainer = Color(0xFFE3F8EA),
    background = Color(0xFF14171C),
    onBackground = Color(0xFFF2F4F7),
    surface = Color(0xFF14171C),
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = Color(0xFF252A32),
    onSurfaceVariant = Color(0xFFA9B1BD),
    outline = Color(0xFF4A5260),
)

@Composable
fun TunerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
