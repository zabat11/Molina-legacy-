package co.molinalegacy.musica

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalGusto = staticCompositionLocalOf { Gusto() }

// --- Colores ---

/** El color de la app (Violeta Molina, o el que usted escoja): para lo activo, para letras, y para lo que va encima de un botón. */
val Acento @Composable get() = MaterialTheme.colorScheme.primary
val AcentoClaro @Composable get() = MaterialTheme.colorScheme.secondary
val SobreAcento @Composable get() = MaterialTheme.colorScheme.onPrimary
val Negro = Color(0xFF050505)
val Negro2 = Color(0xFF111111)
val Superficie = Color(0xFF191919)
val SuperficieAlta = Color(0xFF232326)
val Gris = Color(0xFF92929B)
val Blanco = Color.White
val Raya = Color(0xFF2A2A2E)

// --- Medidas: todas las pantallas usan estas ---

object Medida {
    /** Margen de los lados. */
    val borde = 20.dp
    val chico = 8.dp
    val medio = 12.dp
    val grande = 16.dp
    /** Aire entre una sección y otra. */
    val seccion = 28.dp
    val portada = 52.dp
    val icono = 24.dp
}

object Forma {
    val portada = RoundedCornerShape(8.dp)
    val portadaGrande = RoundedCornerShape(12.dp)
    val tarjeta = RoundedCornerShape(16.dp)
    val hoja = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

// --- Letras ---

@OptIn(ExperimentalTextApi::class)
private fun familia(archivo: Int) = FontFamily(listOf(400, 500, 600, 700).map {
    Font(archivo, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})
private val Figtree = familia(R.font.figtree)
private val Gabarito = familia(R.font.gabarito)

private fun letras(x: Float): Typography {
    fun l(f: FontFamily, tam: Int, alto: Int, peso: Int, aire: Double = 0.0) = TextStyle(fontFamily = f, fontWeight = FontWeight(peso), fontSize = (tam * x).sp, lineHeight = (alto * x).sp, letterSpacing = aire.sp)
    return Typography(
        headlineMedium = l(Gabarito, 28, 33, 700, -.3), headlineSmall = l(Gabarito, 24, 29, 700, -.2),
        titleLarge = l(Gabarito, 21, 26, 600, -.1), titleMedium = l(Gabarito, 17, 22, 600), titleSmall = l(Figtree, 15, 20, 600),
        bodyLarge = l(Figtree, 16, 21, 500), bodyMedium = l(Figtree, 14, 19, 400), bodySmall = l(Figtree, 13, 17, 400),
        labelLarge = l(Figtree, 15, 20, 600), labelMedium = l(Figtree, 13, 17, 600), labelSmall = l(Figtree, 13, 17, 500),
    )
}

@Composable
fun Tema(gusto: Gusto = Gusto(), contenido: @Composable () -> Unit) {
    val fuerte = remember(gusto.color) { legible(gusto.color, 2.6) }
    val claro = remember(gusto.color) { legible(gusto.color, 6.0) }
    MaterialTheme(
        darkColorScheme(
            primary = Color(fuerte), onPrimary = Color(encima(fuerte)), secondary = Color(claro), background = Negro, onBackground = Blanco,
            surface = Negro, onSurface = Blanco, onSurfaceVariant = Gris, surfaceVariant = Superficie, surfaceContainerLowest = Negro, surfaceContainerLow = Negro2, surfaceContainer = Superficie,
            surfaceContainerHigh = Superficie, surfaceContainerHighest = SuperficieAlta, outline = Color(0xFF6B6B74), outlineVariant = Raya,
        ),
        shapes = Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), Forma.tarjeta, RoundedCornerShape(20.dp), RoundedCornerShape(24.dp)),
        typography = remember(gusto.tamano) { letras(gusto.tamano) },
    ) { CompositionLocalProvider(LocalGusto provides gusto, content = contenido) }
}
