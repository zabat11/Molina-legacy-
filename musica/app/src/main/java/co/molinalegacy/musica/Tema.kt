package co.molinalegacy.musica

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

val LocalGusto = staticCompositionLocalOf { Gusto() }

/** El color de la app: para iconos y botones, para letras, y para lo que va encima de un botón. */
val Acento @Composable get() = MaterialTheme.colorScheme.primary
val AcentoClaro @Composable get() = MaterialTheme.colorScheme.secondary
val SobreAcento @Composable get() = MaterialTheme.colorScheme.onPrimary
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
fun Tema(gusto: Gusto = Gusto(), contenido: @Composable () -> Unit) {
    val t = Typography()
    fun TextStyle.a(familia: FontFamily, peso: Int = 400) = copy(fontFamily = familia, fontWeight = FontWeight(peso), fontSize = fontSize * gusto.tamano, lineHeight = lineHeight * gusto.tamano)
    val fuerte = remember(gusto.color) { legible(gusto.color, 2.6) }
    val claro = remember(gusto.color) { legible(gusto.color, 6.0) }
    MaterialTheme(
        darkColorScheme(
            primary = Color(fuerte), onPrimary = Color(encima(fuerte)), secondary = Color(claro), background = Color.Black, onBackground = Color.White,
            surface = Color.Black, onSurface = Color.White, onSurfaceVariant = Gris, surfaceContainer = Panel, surfaceContainerLow = Panel,
            surfaceContainerHigh = Color(0xFF1D1B23), surfaceContainerHighest = Color(0xFF25232C), outlineVariant = Raya,
        ),
        typography = Typography(
            headlineSmall = t.headlineSmall.a(Gabarito, 600),
            titleLarge = t.titleLarge.a(Gabarito, 600),
            titleMedium = t.titleMedium.a(Gabarito, 600),
            bodyLarge = t.bodyLarge.a(Figtree, 500),
            bodyMedium = t.bodyMedium.a(Figtree),
            bodySmall = t.bodySmall.a(Figtree),
            labelLarge = t.labelLarge.a(Figtree, 600),
            labelMedium = t.labelMedium.a(Figtree),
        ),
    ) { CompositionLocalProvider(LocalGusto provides gusto, content = contenido) }
}
