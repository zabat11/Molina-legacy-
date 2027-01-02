package co.molinalegacy.musica

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun PantallaSonido(s: Sonido, poner: (Sonido) -> Unit, volver: () -> Unit) = Column {
    Barra("Sonido", volver)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), Arrangement.spacedBy(Medida.medio)) {
        Tarjeta {
            Interruptor("Ecualizador", s.activo, "Bajos a la izquierda, brillos a la derecha") { poner(s.copy(activo = it)) }
            Opciones(preajustes.map { it.first } + "A mi gusto", preajustes.indexOfFirst { it.second == s.bandas }.let { if (it < 0) preajustes.size else it }) { i ->
                preajustes.getOrNull(i)?.let { poner(s.copy(activo = true, bandas = it.second)) }
            }
            Bandas(s, poner)
            Deslizador("Bajo extra", s.bajos) { poner(s.copy(activo = s.activo || it > 0, bajos = it)) }
        }
        Tarjeta {
            Deslizador("Paso suave", s.cruce.toFloat(), if (s.cruce == 0) "Apagado" else "${s.cruce} s", 0f..TOPE_CRUCE.toFloat(), TOPE_CRUCE - 1) { v -> poner(s.copy(cruce = v.roundToInt())) }
            Nota("El final de una canción se mezcla con el comienzo de la otra. Empieza a notarse desde la próxima; si usted salta a otra, el cambio es directo.")
        }
        Tarjeta {
            Interruptor("Adelanto de la siguiente", s.adelanto > 0, "A mitad de la canción se asoma un pedazo de la que sigue") { poner(s.copy(adelanto = if (it) 12 else 0)) }
            if (s.adelanto > 0) Deslizador("Cuánto dura", s.adelanto.toFloat(), "${s.adelanto} s", ADELANTOS.first.toFloat()..ADELANTOS.last.toFloat(), ADELANTOS.last - ADELANTOS.first - 1) { v -> poner(s.copy(adelanto = v.roundToInt())) }
            Nota("Si las dos pegan en ritmo y en tono, suenan juntas y a compás. Si no, la que suena baja el volumen mientras la otra se asoma.")
        }
        Tarjeta {
            Interruptor("Voz de Molina Legacy", s.locucion > 0, "De vez en cuando, a mitad de una canción, una frase para usted") { poner(s.copy(locucion = if (it) 2 else 0)) }
            if (s.locucion > 0) Opciones(listOf("Poquito", "Normal", "Seguido"), s.locucion - 1) { poner(s.copy(locucion = it + 1)) }
            Nota(if (s.locucion > 0) "Habla más o menos cada ${CADA[s.locucion]} canciones y no repite frase hasta que pasen todas." else "Frases de éxito, abundancia, crecimiento, alma, cuerpo y espíritu.")
        }
        Tarjeta { Interruptor("Volumen parejo", s.parejo, "Para que una canción no suene duro y la otra pasito. Las muy duras bajan un poco.") { poner(s.copy(parejo = it)) } }
    }
}

/** La curva que se está oyendo. Cada punto se arrastra, o se toca donde debe quedar. */
@Composable
private fun Bandas(s: Sonido, poner: (Sonido) -> Unit) = Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
    val linea = if (s.activo) Acento else Gris
    val lados = Modifier.fillMaxWidth()
    Row(lados) { s.bandas.forEach { v -> Text("${if (v > 0) "+" else ""}${v.roundToInt()}", Modifier.weight(1f).clearAndSetSemantics {}, if (v == 0f || !s.activo) Gris else Blanco, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) } }
    Box(lados.height(196.dp).padding(vertical = 6.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val m = 10.dp.toPx(); val util = size.height - 2 * m; val paso = size.width / s.bandas.size
            fun y(db: Float) = m + (1 - (db + TOPE_DB) / (2 * TOPE_DB)) * util
            listOf(TOPE_DB, TOPE_DB / 2, 0f, -TOPE_DB / 2, -TOPE_DB).forEach { drawLine(Color(if (it == 0f) 0xFF4A4A52 else 0xFF2A2A2E), Offset(0f, y(it)), Offset(size.width, y(it)), 1.dp.toPx()) }
            val puntos = s.bandas.mapIndexed { i, v -> Offset(paso * (i + .5f), y(v)) }
            val curva = Path().apply {
                moveTo(0f, puntos[0].y); lineTo(puntos[0].x, puntos[0].y)
                puntos.zipWithNext { a, b -> val x = (a.x + b.x) / 2; cubicTo(x, a.y, x, b.y, b.x, b.y) }
                lineTo(size.width, puntos.last().y)
            }
            val area = Path().apply { addPath(curva); lineTo(size.width, y(0f)); lineTo(0f, y(0f)); close() }
            drawPath(area, linea, if (s.activo) .22f else .08f)
            drawPath(curva, linea, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            puntos.forEach { drawCircle(Superficie, 11.dp.toPx(), it); drawCircle(if (s.activo) Blanco else Gris, 8.dp.toPx(), it) }
        }
        Row(Modifier.matchParentSize()) {
            s.bandas.forEachIndexed { i, v -> Banda(i, v, Modifier.weight(1f).fillMaxHeight()) { n -> poner(s.copy(activo = true, bandas = s.bandas.toMutableList().also { it[i] = n })) } }
        }
    }
    Row(lados) { tonos.forEach { Text(if (it >= 1000) "${it / 1000}k" else "$it", Modifier.weight(1f).clearAndSetSemantics {}, Gris, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) } }
}

@Composable
private fun Banda(i: Int, valor: Float, modifier: Modifier, cambiar: (Float) -> Unit) {
    val poner by rememberUpdatedState(cambiar)
    Box(
        modifier.clearAndSetSemantics {
            contentDescription = "${tonos[i]} hercios, ${valor.roundToInt()} decibeles"
            progressBarRangeInfo = ProgressBarRangeInfo(valor, -TOPE_DB..TOPE_DB, 23)
            setProgress { poner(it.coerceIn(-TOPE_DB, TOPE_DB).roundToInt().toFloat()); true }
        }
            .pointerInput(i) { detectTapGestures { poner(aDb(it.y, size.height)) } }
            .pointerInput(i) { detectVerticalDragGestures { c, _ -> c.consume(); poner(aDb(c.position.y, size.height)) } },
    )
}

private fun Density.aDb(y: Float, alto: Int): Float { val m = 10.dp.toPx(); return ((1 - ((y - m) / (alto - 2 * m)).coerceIn(0f, 1f)) * 2 * TOPE_DB - TOPE_DB).roundToInt().toFloat() }
