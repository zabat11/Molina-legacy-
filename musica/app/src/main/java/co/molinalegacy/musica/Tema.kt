package co.molinalegacy.musica

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

val Violeta = Color(0xFF7A2BFF)
val VioletaClaro = Color(0xFFB58CFF)
val Gris = Color(0xFFA9A6B3)
val Raya = Color(0xFF1B1A20)
val Panel = Color(0xFF141318)

@OptIn(ExperimentalTextApi::class)
private fun familia(archivo: Int) = FontFamily(listOf(400, 500, 600, 700).map {
    Font(archivo, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})
private val Figtree = familia(R.font.figtree)
private val Gabarito = familia(R.font.gabarito)

@Composable
fun Tema(contenido: @Composable () -> Unit) {
    val t = Typography()
    MaterialTheme(
        darkColorScheme(
            primary = Violeta, onPrimary = Color.White, secondary = VioletaClaro, background = Color.Black, onBackground = Color.White,
            surface = Color.Black, onSurface = Color.White, onSurfaceVariant = Gris, surfaceContainer = Panel, surfaceContainerLow = Panel,
            surfaceContainerHigh = Color(0xFF1D1B23), surfaceContainerHighest = Color(0xFF25232C), outlineVariant = Raya,
        ),
        typography = Typography(
            headlineSmall = t.headlineSmall.copy(fontFamily = Gabarito, fontWeight = FontWeight(600)),
            titleLarge = t.titleLarge.copy(fontFamily = Gabarito, fontWeight = FontWeight(600)),
            titleMedium = t.titleMedium.copy(fontFamily = Gabarito, fontWeight = FontWeight(600)),
            bodyLarge = t.bodyLarge.copy(fontFamily = Figtree, fontWeight = FontWeight(500)),
            bodyMedium = t.bodyMedium.copy(fontFamily = Figtree),
            bodySmall = t.bodySmall.copy(fontFamily = Figtree),
            labelLarge = t.labelLarge.copy(fontFamily = Figtree, fontWeight = FontWeight(600)),
            labelMedium = t.labelMedium.copy(fontFamily = Figtree),
        ),
        content = contenido,
    )
}
