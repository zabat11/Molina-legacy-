package co.molinalegacy.musica

import android.graphics.Bitmap
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class Efecto(val nombre: String) {
    NINGUNO("Sin efecto"), CRISTALES("Cristales"), RAYOS("Rayos"), PUNTOS("Puntos"), OLAS("Olas"), HILOS("Hilos"), CHISPAS("Chispas"), LATIDO("Latido Molina")
}

/** Qué parte del cuadro ocupa la carátula cuando hay efecto; lo demás es para que se mueva. */
const val PARTE_CARATULA = .74f

/** El sonido ya suavizado para dibujarlo. */
class Onda {
    val bandas = FloatArray(BANDAS)
    private val nuevas = FloatArray(BANDAS)
    private var media = 0f
    /** Golpe del bajo: salta y se apaga. */
    var golpe = 0f; private set
    /** Segundos de animación. */
    var t = 0f; private set
    val quieta get() = golpe < .01f && bandas.all { it < .01f }

    fun avanzar(seg: Float, suena: Boolean, leer: (FloatArray) -> Unit) {
        if (suena) leer(nuevas) else nuevas.fill(0f)
        t += seg * if (suena) 1f else .3f
        val sube = 1 - Math.exp(-seg / .03).toFloat(); val baja = 1 - Math.exp(-seg / .16).toFloat()
        for (i in bandas.indices) bandas[i] += (nuevas[i] - bandas[i]) * if (nuevas[i] > bandas[i]) sube else baja
        var bajo = 0f
        for (i in 0 until 8) bajo += nuevas[i] / 8
        media += (bajo - media) * (1 - Math.exp(-seg / .6).toFloat())
        golpe = maxOf(((bajo - media) * 2.5f).coerceIn(0f, 1f), golpe * Math.exp(-seg / .22).toFloat())
    }

    /** Fuerza en un punto de la vuelta (0 a 1): de un lado los graves, del otro los agudos, y vuelve sin corte. */
    fun en(vuelta: Float): Float {
        val x = (1 - abs(((vuelta % 1f + 1f) % 1f) * 2 - 1)) * (BANDAS - 1)
        val i = x.toInt().coerceAtMost(BANDAS - 2)
        return bandas[i] + (bandas[i + 1] - bandas[i]) * (x - i)
    }

    fun parte(desde: Int, hasta: Int): Float { var s = 0f; for (i in desde until hasta) s += bandas[i]; return s / (hasta - desde) }

    companion object {
        /** Un instante cualquiera de música, para las muestras. */
        fun deMuestra() = Onda().apply { repeat(12) { n -> avanzar(.1f, true) { b -> for (i in b.indices) b[i] = (.25f + .75f * abs(sin(i * .9f + n * .1f))) * (1 - i * .6f / BANDAS) * if (n == 11) 1f else .6f } } }
    }
}

/** Mueve la onda mientras se ve y suena; en pausa se calma y deja de gastar batería. */
@Composable
fun ondaViva(suena: Boolean, activo: Boolean): Pair<Onda, LongState> {
    val onda = remember { Onda() }
    val tic = remember { mutableLongStateOf(0L) }
    val vida = LocalLifecycleOwner.current
    LaunchedEffect(suena, activo, vida) {
        if (activo) vida.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Oido.mirando = true
            try {
                var antes = 0L
                while (suena || !onda.quieta) withInfiniteAnimationFrameNanos { ahora ->
                    if (antes > 0) onda.avanzar(((ahora - antes) / 1e9f).coerceIn(0f, .1f), suena) { Oido.bandas(it) }
                    antes = ahora
                    tic.longValue++
                }
            } finally { Oido.mirando = false }
        }
    }
    return onda to tic
}

/** El color más vivo de la carátula; null si es gris o no hay. */
fun colorVivo(b: Bitmap?): Int? {
    val chica = Bitmap.createScaledBitmap((b ?: return null).copy(Bitmap.Config.ARGB_8888, false) ?: return null, 24, 24, true)
    val p = IntArray(576).also { chica.getPixels(it, 0, 24, 0, 0, 24, 24) }
    val peso = FloatArray(12); val mejor = Array(12) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (c in p) {
        android.graphics.Color.colorToHSV(c, hsv)
        val viveza = hsv[1] * hsv[2]
        if (viveza < .2f) continue
        val g = (hsv[0] / 30).toInt().coerceIn(0, 11)
        peso[g] += viveza
        if (viveza > mejor[g][1] * mejor[g][2]) hsv.copyInto(mejor[g])
    }
    val g = peso.indices.maxBy { peso[it] }
    return if (peso[g] < 6) null else android.graphics.Color.HSVToColor(mejor[g])
}

private fun DrawScope.punto(vuelta: Float, r: Float): Offset { val a = (vuelta * 2 * PI - PI / 2).toFloat(); return Offset(center.x + cos(a) * r, center.y + sin(a) * r) }

private inline fun DrawScope.curva(pasos: Int = 180, radio: (Float) -> Float) = Path().apply {
    for (i in 0 until pasos) { val v = i / pasos.toFloat(); val q = punto(v, radio(v)); if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }
    close()
}

fun DrawScope.dibujar(efecto: Efecto, o: Onda, color: Color) {
    val borde = size.minDimension / 2 * PARTE_CARATULA
    val r = borde * 1.05f
    val alto = size.minDimension / 2 - r
    val linea = (size.minDimension / 300).coerceIn(1f, 2.dp.toPx())
    val vuelta = o.t * .02f // los graves no se quedan siempre en el mismo sitio
    fun seno(x: Float) = sin(x.toDouble()).toFloat()
    val giro = (2 * PI).toFloat()
    when (efecto) {
        Efecto.NINGUNO -> Unit
        Efecto.CRISTALES -> {
            val lazos = 20
            fun ancho(v: Float) = alto * .8f * o.en(v + vuelta)
            fun trenza(v: Float, lado: Int) = r + ancho(v) * (1 + lado * seno(v * lazos * giro / 2)) / 2
            for (lado in intArrayOf(-1, 1)) drawPath(curva(360) { trenza(it, lado) }, color, style = Stroke(linea * 1.4f))
            for (i in 0 until lazos * 4) { val v = (i + .5f) / (lazos * 4); drawLine(color, punto(v, trenza(v, -1)), punto(v, trenza(v, 1)), linea) }
            for (i in 0 until 9) {
                val f = (o.t * (.12f + i % 3 * .04f) + i * .37f) % 1f
                val c = punto(i * .381f, r + alto * f); val lado = alto * (.1f + i % 4 * .03f)
                val t = Path().apply { for (k in 0..2) { val a = o.t + i + k * giro / 3; val x = c.x + lado * cos(a); val y = c.y + lado * sin(a); if (k == 0) moveTo(x, y) else lineTo(x, y) }; close() }
                drawPath(t, color, (1 - f) * (.15f + .6f * o.golpe), Stroke(linea))
            }
        }
        Efecto.RAYOS -> for (i in 0 until 100) {
            val v = i / 100f; val f = o.en(v + vuelta); val g = size.minDimension / 110
            drawLine(color, punto(v, r), punto(v, r + alto * (.35f + .6f * f)), g * .5f, StrokeCap.Round, alpha = .1f + .2f * f)
            drawLine(color, punto(v, r), punto(v, r + alto * (.06f + .6f * f)), g, StrokeCap.Round, alpha = .6f + .4f * f)
        }
        Efecto.PUNTOS -> for (i in 0 until 84) {
            val v = i / 84f; val f = o.en(v + vuelta); val g = size.minDimension / 95
            drawLine(color, punto(v, r + g / 2), punto(v, r + g / 2 + .01f + alto * .8f * f), g * (1 + .4f * f), StrokeCap.Round)
        }
        Efecto.OLAS -> for (j in 0 until 4) {
            val f = o.parte(j * 9, j * 9 + 12)
            drawPath(curva { borde + alto * (.08f + f * (.45f + .28f * seno((j + 2) * it * giro + o.t * (.9f + j * .3f) * if (j % 2 == 0) 1 else -1) + .15f * o.golpe)) }, if (j % 2 == 0) color else androidx.compose.ui.graphics.lerp(color, Color.White, .45f), .3f)
        }
        Efecto.HILOS -> for (j in 0 until 5) {
            val f = o.parte(j * 8, j * 8 + 12)
            drawPath(curva { r + alto * (.3f + .5f * f * seno((j + 3) * it * giro + o.t * (1.1f + j * .25f) * if (j % 2 == 0) 1 else -1).coerceAtLeast(-.58f) + .12f * o.golpe) }, color, .95f - j * .14f, Stroke(linea * 1.3f))
        }
        Efecto.CHISPAS -> {
            drawPath(curva { r + alto * .28f * o.en(it + vuelta) }, color, .8f, Stroke(linea * .8f))
            for (i in 0 until 110) {
                val v = i / 110f; val f = o.en(v + vuelta); val lejos = r + alto * (.12f + .6f * f)
                drawLine(color, punto(v, r + alto * .28f * f), punto(v, lejos), linea * .7f, alpha = .3f)
                drawCircle(color, size.minDimension / 210, punto(v, lejos))
            }
            for (i in 0 until 26) { val f = (o.t * (.35f + i % 5 * .08f) + i * .618f) % 1f; drawCircle(color, size.minDimension / 150 * (1 - f * .6f), punto(i * .381f + f * .04f, r + alto * (.2f + .8f * f)), (1 - f) * o.golpe) }
        }
        Efecto.LATIDO -> {
            for (j in 0 until 4) { val f = (o.t * .45f + j / 4f) % 1f; drawCircle(color, r + alto * f, alpha = (1 - f) * (.1f + .7f * o.parte(0, 8)), style = Stroke(linea * (1 + 3 * (1 - f) * o.golpe))) }
            drawCircle(color, r, style = Stroke(linea * (1.5f + 4 * o.golpe)))
            // Dos picos arriba, como orejas de lobo, que se levantan con el bajo.
            for (lado in intArrayOf(-1, 1)) {
                val punta = punto(lado * .085f, r + alto * (.25f + .7f * o.golpe))
                drawPath(Path().apply { val a = punto(lado * .035f, r); val b = punto(lado * .14f, r); moveTo(a.x, a.y); lineTo(punta.x, punta.y); lineTo(b.x, b.y) }, color, style = Stroke(linea * 1.8f, cap = StrokeCap.Round))
            }
        }
    }
}
