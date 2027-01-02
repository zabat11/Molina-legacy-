package co.molinalegacy.musica

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/*
 * Los íconos de Molina Music, dibujados con las reglas del logo: figuras llenas de esquinas
 * redondas, un solo toque de color y un corte limpio entre los dos. Donde se puede, el toque
 * es el mismo triángulo del logo.
 */

/** Los trazos se calculan en grande para que las curvas queden finas. */
private const val GRANDE = 20f

/** Un ícono en una cuadrícula de 24: la figura y su toque de color. */
class Dibujo(private val trazar: Trazos.() -> Unit) {
    private val trazos by lazy { Trazos().apply(trazar) }
    internal val figura get() = trazos.figura
    internal val toque get() = trazos.color
}

class Trazos {
    internal val figura = Path()
    internal val color = Path()

    private fun camino(d: String) = PathParser().parsePathString(d).toPath().asAndroidPath().apply { transform(Matrix().apply { setScale(GRANDE, GRANDE) }) }
    private fun borde(p: Path, ancho: Float) = Path().also {
        Paint().apply { style = Paint.Style.STROKE; strokeWidth = ancho * GRANDE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }.getFillPath(p, it)
    }

    fun lleno(d: String) { figura.op(camino(d), Path.Op.UNION) }
    fun linea(d: String, ancho: Float = 2.2f) { figura.op(borde(camino(d), ancho), Path.Op.UNION) }
    /** Solo el borde, por dentro de la figura. */
    fun contorno(d: String, ancho: Float = 2.2f) { val p = camino(d); figura.op(borde(p, ancho * 2).apply { op(p, Path.Op.INTERSECT) }, Path.Op.UNION) }
    fun hueco(d: String) { figura.op(camino(d), Path.Op.DIFFERENCE) }
    fun ranura(d: String, ancho: Float) { figura.op(borde(camino(d), ancho), Path.Op.DIFFERENCE) }
    /** El toque de color; [corte] es el aire que deja contra la figura. */
    fun toque(d: String, corte: Float = 0f) = colorear(camino(d), corte)
    fun toqueLinea(d: String, ancho: Float = 2.4f, corte: Float = 0f) = colorear(borde(camino(d), ancho), corte)

    private fun colorear(p: Path, corte: Float) {
        if (corte > 0) { figura.op(p, Path.Op.DIFFERENCE); figura.op(borde(p, corte * 2), Path.Op.DIFFERENCE) }
        color.op(p, Path.Op.UNION)
    }
}

@Composable
fun Icono(dibujo: Dibujo, que: String?, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, toque: Color = color) = Spacer(
    (if (que == null) modifier else modifier.semantics { contentDescription = que; role = Role.Image }).size(24.dp).drawBehind {
        scale(size.minDimension / 24 / GRANDE, Offset.Zero) {
            val x = (size.width - size.minDimension) / 2; val y = (size.height - size.minDimension) / 2
            val k = 24 * GRANDE / size.minDimension
            drawContext.transform.translate(x * k, y * k)
            drawPath(dibujo.figura.asComposePath(), color); drawPath(dibujo.toque.asComposePath(), toque)
        }
    },
)

/** El ícono con los colores de la marca: blanco con el toque del color escogido. */
@Composable
fun IconoMarca(dibujo: Dibujo, modifier: Modifier = Modifier, color: Color = Blanco) = Icono(dibujo, null, modifier, color, Acento)

// --- Figuras ---

private fun circulo(x: Float, y: Float, r: Float) = "M${x - r},$y a$r,$r 0 1 1 ${2 * r},0 a$r,$r 0 1 1 ${-2 * r},0 Z"
private fun cuadro(x: Float, y: Float, w: Float, h: Float, r: Float) = "M${x + r},$y h${w - 2 * r} a$r,$r 0 0 1 $r,$r v${h - 2 * r} a$r,$r 0 0 1 ${-r},$r h${-(w - 2 * r)} a$r,$r 0 0 1 ${-r},${-r} v${-(h - 2 * r)} a$r,$r 0 0 1 $r,${-r} Z"
/** Parte de un círculo, en grados desde la derecha y en el sentido del reloj. */
private fun arco(x: Float, y: Float, r: Float, desde: Int, hasta: Int): String {
    fun p(g: Int) = "${x + r * cos(g * PI / 180).toFloat()},${y + r * sin(g * PI / 180).toFloat()}"
    return "M${p(desde)} A$r,$r 0 ${if (hasta - desde > 180) 1 else 0} 1 ${p(hasta)}"
}
/** Esquinas (x, y) redondeadas; [recorte] dice cuánto antes de cada esquina empieza la curva. */
private fun esquinas(puntos: List<Pair<Float, Float>>, recorte: List<Float>) = buildString {
    puntos.forEachIndexed { i, (x, y) ->
        val t = recorte[i % recorte.size]
        fun hacia(q: Pair<Float, Float>): Pair<Float, Float> { val l = hypot(q.first - x, q.second - y); return (q.first - x) / l to (q.second - y) / l }
        val a = hacia(puntos[(i + puntos.size - 1) % puntos.size]); val b = hacia(puntos[(i + 1) % puntos.size])
        val r = t * tan(acos((a.first * b.first + a.second * b.second).coerceIn(-1f, 1f)) / 2)
        append(if (i == 0) "M" else "L").append("${x + a.first * t},${y + a.second * t} A$r,$r 0 0 ${if (a.first * b.second - a.second * b.first < 0) 1 else 0} ${x + b.first * t},${y + b.second * t} ")
    }
    append("Z")
}
/** El triángulo del logo, con su esquina de arriba a la izquierda en (x, y). */
private fun triangulo(x: Float, y: Float, alto: Float, alReves: Boolean = false): String {
    val e = alto / 281
    val p = listOf(0f to -29f, 264f to 139f, 0f to 306f).map { (a, b) -> (if (alReves) x + (238 - a) * e else x + a * e) to y + b * e }
    return esquinas(p, listOf(65f, 48f, 57f).map { it * e })
}
private fun brillo(x: Float, y: Float, r: Float): String { val c = r * .17f; return "M$x,${y - r} Q${x + c},${y - c} ${x + r},$y Q${x + c},${y + c} $x,${y + r} Q${x - c},${y + c} ${x - r},$y Q${x - c},${y - c} $x,${y - r} Z" }

private const val CORAZON = "M12,20.8 C11.5,20.8 11.1,20.6 10.7,20.3 C5.6,16.2 2.3,13.2 2.3,9.1 C2.3,6 4.7,3.6 7.6,3.6 C9.4,3.6 11,4.5 12,5.9 C13,4.5 14.6,3.6 16.4,3.6 C19.3,3.6 21.7,6 21.7,9.1 C21.7,13.2 18.4,16.2 13.3,20.3 C12.9,20.6 12.5,20.8 12,20.8 Z"
private const val CARPETA = "M2.2,6.4 C2.2,4.9 3.4,3.7 4.9,3.7 H8.5 C9.3,3.7 10,4 10.5,4.6 L11.9,6.2 H18.7 C20.2,6.2 21.4,7.4 21.4,8.9 V17 C21.4,18.5 20.2,19.7 18.7,19.7 H4.9 C3.4,19.7 2.2,18.5 2.2,17 Z"
private const val BANDEJA = "M4,15.6 V17.4 C4,19.1 5.1,20.2 6.8,20.2 H17.2 C18.9,20.2 20,19.1 20,17.4 V15.6"

object Dibujos {
    // Su música
    val Cancion = Dibujo { lleno(circulo(8.1f, 17.3f, 4.1f)); linea("M11,17.3 V4.3", 2.4f); toque(triangulo(13.3f, 3.1f, 8.8f)) }
    val Album = Dibujo { lleno(circulo(12f, 12f, 9.8f)); hueco(circulo(12f, 12f, 5f)); toque(triangulo(9.9f, 9.1f, 5.8f)) }
    val Artista = Dibujo { lleno(circulo(10.4f, 7f, 4.5f)); lleno("M2.3,20 C2.3,15.8 5.8,13 10.4,13 C15,13 18.5,15.8 18.5,20 C18.5,20.9 17.9,21.5 17,21.5 H3.8 C2.9,21.5 2.3,20.9 2.3,20 Z"); toque(triangulo(14.4f, 12.2f, 9.4f), 1.4f) }
    val Carpeta = Dibujo { lleno(CARPETA); toque(triangulo(14.2f, 11.6f, 10f), 1.4f) }
    val Genero = Dibujo { toque(triangulo(3f, 2.3f, 9.8f)); lleno(cuadro(13.2f, 2.8f, 8.6f, 8.6f, 2.4f)); lleno(circulo(12f, 17.2f, 4.7f)) }
    val Lista = Dibujo { linea("M3.8,5.4 H20 M3.8,11.6 H10.6 M3.8,17.8 H10.6", 2.5f); toque(triangulo(13.5f, 9.8f, 10.8f)) }
    val Memoria = Dibujo { linea(arco(12f, 12f, 7.9f, 8, 236), 3.8f); toqueLinea(arco(12f, 12f, 7.9f, 276, 328), 3.8f) }
    val Voz = Dibujo { lleno(cuadro(8.1f, 2.2f, 7.8f, 12.6f, 3.9f)); toqueLinea("M4.4,11.6 C4.4,15.8 7.6,18.6 12,18.6 C16.4,18.6 19.6,15.8 19.6,11.6 M12,18.6 V21", 2.2f, .9f) }

    // Lo que la app aprende
    val ParaUsted = Dibujo { brillo(10f, 13.4f, 8f).let { lleno(it); linea(it, 1.2f) }; brillo(19f, 5f, 3.4f).let { toque(it); toqueLinea(it, .8f) } }
    val Favoritas = Dibujo { lleno(CORAZON); toque(triangulo(14.2f, 12f, 9.6f), 1.4f) }
    val HaceRato = Dibujo { linea("M5.8,3.3 H18.2 M5.8,20.7 H18.2", 2.3f); lleno(esquinas(listOf(5.6f to 6f, 18.4f to 6f, 12f to 12.9f), listOf(1.5f, 1.5f, 1.2f))); toque(esquinas(listOf(12f to 11.1f, 18.4f to 18f, 5.6f to 18f), listOf(1.2f, 1.5f, 1.5f)), .8f) }
    val Nuevas = Dibujo { lleno(cuadro(2.6f, 2.6f, 16f, 16f, 4.2f)); toqueLinea("M17.4,12.8 V21.4 M13.1,17.1 H21.7", 2.8f, 1.4f) }
    val Recientes = Dibujo { contorno(circulo(12f, 12f, 9.8f), 2.4f); toqueLinea("M12,7.2 V12.4 L15.4,14.4", 2.5f) }
    val Corona = Dibujo { lleno(esquinas(listOf(1.9f to 5.2f, 7.5f to 9.9f, 12f to 2.4f, 16.5f to 9.9f, 22.1f to 5.2f, 20.2f to 15.9f, 3.8f to 15.9f), listOf(1.6f, .8f, 1.3f, .8f, 1.6f, 1.2f, 1.2f))); toque(cuadro(4f, 17.7f, 16f, 3.2f, 1.6f)) }

    // El reproductor
    val Tocar = Dibujo { lleno(triangulo(5.6f, 3.2f, 17.6f)) }
    val Pausa = Dibujo { lleno(cuadro(5.1f, 3.8f, 5f, 16.4f, 1.9f)); lleno(cuadro(13.9f, 3.8f, 5f, 16.4f, 1.9f)) }
    val Siguiente = Dibujo { lleno(triangulo(3.6f, 4.6f, 14.8f)); lleno(cuadro(17.6f, 4.8f, 3.1f, 14.4f, 1.55f)) }
    val Anterior = Dibujo { lleno(triangulo(7.87f, 4.6f, 14.8f, true)); lleno(cuadro(3.3f, 4.8f, 3.1f, 14.4f, 1.55f)) }
    val Aleatorio = Dibujo {
        linea("M3,6.8 H4.8 C6.6,6.8 8,7.6 9,9 L13.4,15 C14.4,16.4 15.8,17.2 17.6,17.2 H20 M17.6,14.2 L20.7,17.2 L17.6,20.2")
        toqueLinea("M3,17.2 H4.8 C6.6,17.2 8,16.4 9,15 L13.4,9 C14.4,7.6 15.8,6.8 17.6,6.8 H20 M17.6,3.8 L20.7,6.8 L17.6,9.8", 2.2f, 1.2f)
    }
    val Repetir = Dibujo { linea("M3.8,10.8 V9.8 C3.8,7.6 5.4,6 7.6,6 H19 M16.4,2.9 L19.7,6 L16.4,9.1"); toqueLinea("M20.2,13.2 V14.2 C20.2,16.4 18.6,18 16.4,18 H5 M7.6,14.9 L4.3,18 L7.6,21.1", 2.2f) }
    val RepetirUna = Dibujo { linea("M3.8,10.8 V9.8 C3.8,7.6 5.4,6 7.6,6 H19 M16.4,2.9 L19.7,6 L16.4,9.1"); linea("M10.9,10.6 L12.5,9.7 V14.4", 1.8f); toqueLinea("M20.2,13.2 V14.2 C20.2,16.4 18.6,18 16.4,18 H5 M7.6,14.9 L4.3,18 L7.6,21.1", 2.2f) }
    val Adelante10 = Dibujo { linea(arco(12f, 13f, 8.4f, -20, 268)); lleno(esquinas(listOf(11.6f to .3f, 16.9f to 4.6f, 11.6f to 8.9f), listOf(1f))); diez() }
    val Atras10 = Dibujo { linea(arco(12f, 13f, 8.4f, -88, 200)); lleno(esquinas(listOf(12.4f to .3f, 12.4f to 8.9f, 7.1f to 4.6f), listOf(1f))); diez() }
    private fun Trazos.diez() { toqueLinea("M7.9,11.1 L9.2,10.3 V15.9", 1.7f); toqueLinea(cuadro(12.1f, 10.3f, 3.5f, 5.6f, 1.75f), 1.7f) }
    val Corazon = Dibujo { contorno(CORAZON, 2.2f) }
    val CorazonLleno = Dibujo { lleno(CORAZON) }
    val Efectos = Dibujo { linea("M3.4,10.2 V13.8 M7.7,6.8 V17.2 M16.3,6.8 V17.2 M20.6,10.2 V13.8", 2.4f); toqueLinea("M12,3.2 V20.8", 2.4f) }
    val Sonido = Dibujo { linea("M5.2,3.4 V20.6 M12,3.4 V20.6 M18.8,3.4 V20.6", 2.2f); listOf(5.2f to 15.2f, 12f to 8f, 18.8f to 13.4f).forEach { (x, y) -> toque(circulo(x, y, 2.9f), 1.1f) } }
    val Luna = Dibujo { lleno("M20.3,15.3 C19.2,15.8 18,16 16.8,16 C12,16 8.2,12.2 8.2,7.4 C8.2,6 8.5,4.7 9.1,3.5 C9.4,2.8 8.8,2.3 8.1,2.6 C4.7,4.1 2.3,7.6 2.3,11.7 C2.3,17.1 6.7,21.5 12.1,21.5 C16,21.5 19.4,19.2 21,15.9 C21.3,15.2 21,15 20.3,15.3 Z"); brillo(17f, 7f, 4f).let { toque(it); toqueLinea(it, .8f) } }
    val MiMezcla = Dibujo { linea("M12,12 C10,9 8.6,7.3 6.5,7.3 C3.9,7.3 2.3,9.4 2.3,12 C2.3,14.6 3.9,16.7 6.5,16.7 C8.6,16.7 10,15 12,12", 2.4f); toqueLinea("M12,12 C14,9 15.4,7.3 17.5,7.3 C20.1,7.3 21.7,9.4 21.7,12 C21.7,14.6 20.1,16.7 17.5,16.7 C15.4,16.7 14,15 12,12", 2.4f) }

    // Para moverse
    val Volver = Dibujo { linea("M20,12 H4.8 M11,5.4 L4.4,12 L11,18.6", 2.3f) }
    val Seguir = Dibujo { linea("M9,5.6 L15.4,12 L9,18.4", 2.3f) }
    val Subir = Dibujo { linea("M5.6,15 L12,8.6 L18.4,15", 2.3f) }
    val Bajar = Dibujo { linea("M5.6,9 L12,15.4 L18.4,9", 2.3f) }
    val Cerrar = Dibujo { linea("M6,6 L18,18 M18,6 L6,18", 2.3f) }
    val Menu = Dibujo { lleno(circulo(12f, 4.8f, 2f)); lleno(circulo(12f, 19.2f, 2f)); toque(circulo(12f, 12f, 2f)) }
    val Buscar = Dibujo { contorno(circulo(10.3f, 10.3f, 7.9f), 2.4f); toqueLinea("M17,17 L20.5,20.5", 2.9f, .7f) }
    val SinHallar = Dibujo { contorno(circulo(10.3f, 10.3f, 7.9f), 2.4f); linea("M8.3,8.3 L12.3,12.3 M12.3,8.3 L8.3,12.3", 1.8f); toqueLinea("M17,17 L20.5,20.5", 2.9f, .7f) }
    val AMiManera = Dibujo {
        lleno("M12,2.3 C6.6,2.3 2.2,6.6 2.2,12 C2.2,17.4 6.6,21.7 12,21.7 C13.7,21.7 14.8,20.5 14.8,19 C14.8,17.7 13.9,17.1 13.9,16.1 C13.9,15 14.8,14.3 16,14.3 H17.4 C19.8,14.3 21.8,12.7 21.8,10.2 C21.8,5.7 17.4,2.3 12,2.3 Z")
        hueco(circulo(6.9f, 12.2f, 1.5f)); hueco(circulo(9f, 7.3f, 1.5f)); toque(circulo(15.4f, 7.9f, 2.5f), 1.1f)
    }
    val Cuadricula = Dibujo { lleno(cuadro(2.6f, 2.6f, 8.4f, 8.4f, 2.4f)); lleno(cuadro(13f, 2.6f, 8.4f, 8.4f, 2.4f)); lleno(cuadro(2.6f, 13f, 8.4f, 8.4f, 2.4f)); toque(triangulo(13.6f, 12.5f, 9.4f)) }
    val Orden = Dibujo { linea("M3.8,6 H20.2 M3.8,12 H15", 2.4f); toqueLinea("M3.8,18 H9.8", 2.4f) }
    val Ubicar = Dibujo { contorno(circulo(12f, 12f, 8f), 2.2f); linea("M12,2.2 V4.6 M12,19.4 V21.8 M2.2,12 H4.6 M19.4,12 H21.8"); toque(circulo(12f, 12f, 2.9f)) }

    // Acciones
    val Agregar = Dibujo { linea("M12,4.6 V19.4 M4.6,12 H19.4", 2.5f) }
    val Listo = Dibujo { linea("M4.6,12.6 L9.8,17.6 L19.4,6.8", 2.6f) }
    val AgregarLista = Dibujo { linea("M3.8,5.4 H20 M3.8,11.6 H10.2 M3.8,17.8 H10.2", 2.5f); toqueLinea("M17.2,11.4 V20.4 M12.7,15.9 H21.7", 2.5f, 1f) }
    val Despues = Dibujo { linea("M3.8,19 H20.2", 2.5f); toque(triangulo(7.6f, 3f, 11.6f)) }
    val Todas = Dibujo { contorno(cuadro(2.6f, 2.6f, 18.8f, 18.8f, 5f), 2.2f); toqueLinea("M7.7,12.4 L10.8,15.4 L16.4,8.9", 2.4f) }
    val SiSugerir = Dibujo { contorno(circulo(12f, 12f, 9.8f), 2.2f); toqueLinea("M7.7,12.4 L10.8,15.4 L16.4,8.9", 2.4f) }
    val NoSugerir = Dibujo { contorno(circulo(12f, 12f, 9.8f), 2.2f); toqueLinea("M8.2,8.2 L15.8,15.8", 2.4f) }
    val Quitar = Dibujo { contorno(circulo(12f, 12f, 9.8f), 2.2f); toqueLinea("M8,12 H16", 2.4f) }
    val Compartir = Dibujo { linea("M17.6,5.4 L6.4,12 L17.6,18.6", 2f); lleno(circulo(17.8f, 5.2f, 3.1f)); lleno(circulo(17.8f, 18.8f, 3.1f)); toque(circulo(5.9f, 12f, 3.5f), 1f) }
    val Editar = Dibujo { lleno(esquinas(listOf(3f to 21.2f, 4.2f to 15.6f, 13.8f to 6f, 18f to 10.2f, 8.4f to 19.8f), listOf(1.2f, .8f, .7f, .7f, .8f))); toque(esquinas(listOf(15.3f to 4.5f, 17.7f to 2.1f, 21.9f to 6.3f, 19.5f to 8.7f), listOf(.7f, 1.4f, 1.4f, .7f))) }
    val Borrar = Dibujo { lleno("M5.4,8.7 H18.6 L17.7,18.9 C17.6,20.5 16.5,21.6 14.9,21.6 H9.1 C7.5,21.6 6.4,20.5 6.3,18.9 Z"); ranura("M10,12.2 V17.8 M14,12.2 V17.8", 1.5f); toqueLinea("M4.2,5.9 H19.8 M9.3,5.6 C9.3,2.4 14.7,2.4 14.7,5.6", 2.2f) }
    val Renombrar = Dibujo { linea("M3.6,6 H13 M8.3,6 V18.4", 2.6f); toqueLinea("M18.4,4 V20 M16.2,4 H20.6 M16.2,20 H20.6", 2f) }
    val Repetidas = Dibujo { lleno(cuadro(8.4f, 2.4f, 13.2f, 13.2f, 3.6f)); toque(cuadro(2.4f, 8.4f, 13.2f, 13.2f, 3.6f), 1.4f) }
    val Ordenar = Dibujo { linea("M3.8,6 H11.4 M3.8,12 H11.4 M3.8,18 H20.2", 2.5f); brillo(17.8f, 8.2f, 5f).let { toque(it); toqueLinea(it, .8f) } }
    val Oculta = Dibujo { lleno(CARPETA); toqueLinea("M4,2.6 L20.8,21.4", 2.3f, 1.3f) }
    val Guardar = Dibujo { linea(BANDEJA, 2.4f); toqueLinea("M12,3.4 V14.2 M7.6,10 L12,14.4 L16.4,10", 2.4f) }
    val Recuperar = Dibujo { linea(BANDEJA, 2.4f); toqueLinea("M12,14.6 V3.8 M7.6,8 L12,3.6 L16.4,8", 2.4f) }
    val Original = Dibujo { linea(arco(12f, 13f, 8.4f, -88, 200)); lleno(esquinas(listOf(12.4f to .3f, 12.4f to 8.9f, 7.1f to 4.6f), listOf(1f))); toque(circulo(12f, 13f, 2.6f)) }
    val Foto = Dibujo { lleno(cuadro(2.3f, 3.6f, 19.4f, 16.8f, 4.2f)); hueco(esquinas(listOf(4.6f to 17.4f, 9.4f to 9.8f, 13f to 14.6f, 14.9f to 12.4f, 19.4f to 17.4f), listOf(1f, .9f, .6f, .7f, 1f))); toque(circulo(16f, 8.5f, 2f), .8f) }
    val AgregarFoto = Dibujo { lleno(cuadro(2.3f, 2.8f, 17.4f, 15.6f, 4f)); hueco(esquinas(listOf(4.4f to 15.6f, 8.8f to 8.4f, 13.2f to 15.6f), listOf(1f, .9f, 1f))); toqueLinea("M17.6,13 V21.6 M13.3,17.3 H21.9", 2.7f, 1.3f) }
}
