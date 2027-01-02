package co.molinalegacy.musica

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun PantallaSonido(s: Sonido, poner: (Sonido) -> Unit, volver: () -> Unit) = Column {
    Barra("Sonido", volver)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Interruptor("Ecualizador", s.activo) { poner(s.copy(activo = it)) }
        Opciones(preajustes.map { it.first } + "A mi gusto", preajustes.indexOfFirst { it.second == s.bandas }.let { if (it < 0) preajustes.size else it }) { i ->
            preajustes.getOrNull(i)?.let { poner(s.copy(activo = true, bandas = it.second)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), Arrangement.SpaceBetween) {
            s.bandas.forEachIndexed { i, v -> Banda(i, v, s.activo, Modifier.weight(1f)) { n -> poner(s.copy(activo = true, bandas = s.bandas.toMutableList().also { it[i] = n })) } }
        }
        Deslizador("Bajo extra", s.bajos) { poner(s.copy(activo = s.activo || it > 0, bajos = it)) }
        Nota("A la izquierda los bajos, a la derecha los brillos. El cambio se oye en menos de un segundo.")
        Seccion("Paso suave entre canciones")
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Slider(s.cruce.toFloat(), { v -> v.roundToInt().let { poner(s.copy(cruce = it)) } }, Modifier.weight(1f).semantics { contentDescription = "Paso suave" }, valueRange = 0f..TOPE_CRUCE.toFloat(), steps = TOPE_CRUCE - 1)
            Text(if (s.cruce == 0) "No" else "${s.cruce} s", Modifier.width(56.dp).padding(start = 12.dp), Color.White, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
        }
        Nota("El final de una canción se mezcla con el comienzo de la otra. Empieza a notarse desde la próxima canción; si usted salta a otra, el cambio es directo.")
        Spacer(Modifier.height(12.dp))
        Interruptor("Volumen parejo", s.parejo) { poner(s.copy(parejo = it)) }
        Nota("Para que una canción no suene duro y la otra pasito. La app oye pedacitos de cada una y ajusta el volumen; las muy duras bajan un poco.")
    }
}

@Composable
private fun Nota(t: String) = Text(t, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), Gris, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Banda(i: Int, valor: Float, activo: Boolean, modifier: Modifier, cambiar: (Float) -> Unit) {
    val nombre = if (tonos[i] >= 1000) "${tonos[i] / 1000}k" else "${tonos[i]}"
    val color = if (activo) Acento else Gris
    val poner by rememberUpdatedState(cambiar)
    Column(
        modifier.clearAndSetSemantics {
            contentDescription = "${tonos[i]} hercios, ${valor.roundToInt()} decibeles"
            progressBarRangeInfo = ProgressBarRangeInfo(valor, -TOPE_DB..TOPE_DB, 23)
            setProgress { poner(it.coerceIn(-TOPE_DB, TOPE_DB).roundToInt().toFloat()); true }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${if (valor > 0) "+" else ""}${valor.roundToInt()}", color = if (valor == 0f) Gris else Color.White, maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodySmall)
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).padding(vertical = 8.dp)
                .pointerInput(i) { detectTapGestures { poner(aDb(it.y, size.height)) } }
                .pointerInput(i) { detectVerticalDragGestures { c, _ -> c.consume(); poner(aDb(c.position.y, size.height)) } },
        ) {
            val m = 10.dp.toPx(); val util = size.height - 2 * m; val x = center.x
            val y = m + (1 - (valor + TOPE_DB) / (2 * TOPE_DB)) * util
            drawLine(Color(0xFF34313D), Offset(x, m), Offset(x, size.height - m), 5.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(x, center.y), Offset(x, y), 5.dp.toPx(), StrokeCap.Round)
            drawCircle(if (activo) Color.White else Gris, 9.dp.toPx(), Offset(x, y))
        }
        Text(nombre, color = Gris, maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodySmall)
    }
}

private fun androidx.compose.ui.unit.Density.aDb(y: Float, alto: Int): Float { val m = 10.dp.toPx(); return ((1 - ((y - m) / (alto - 2 * m)).coerceIn(0f, 1f)) * 2 * TOPE_DB - TOPE_DB).roundToInt().toFloat() }
