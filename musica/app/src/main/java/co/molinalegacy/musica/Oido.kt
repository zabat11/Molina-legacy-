package co.molinalegacy.musica

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

const val BANDAS = 48
private const val VENTANA = 2048
private const val ANILLO = 1 shl 18 // más de 5 segundos a 48 kHz: de sobra para lo que el teléfono lleva adelantado

/**
 * Guarda el último sonido que pasó por el reproductor para dibujarlo, solo mientras alguien mira.
 * Sale de la propia app: no usa el micrófono.
 */
object Oido {
    private val muestras = FloatArray(ANILLO)
    private val re = FloatArray(VENTANA)
    private val im = FloatArray(VENTANA)
    private val suavizado = FloatArray(VENTANA) { (.5 - .5 * cos(2 * PI * it / (VENTANA - 1))).toFloat() }
    @Volatile private var hz = 44_100
    /** Por dónde va lo que sale del parlante, y cuándo se supo. */
    @Volatile private var donde = 0L
    @Volatile private var cuando = 0L
    private var techo = PISO

    @Volatile var mirando = false
        set(si) { if (si && !field) muestras.fill(0f); field = si }

    fun formato(hz: Int) { this.hz = hz }
    fun va(us: Long, ahora: Long = System.nanoTime()) { donde = us; cuando = ahora }

    /** [pcm] trae varios canales intercalados; aquí se vuelven uno. */
    fun oir(pcm: ByteBuffer, us: Long, canales: Int, flotante: Boolean) {
        if (!mirando || canales < 1) return
        val b = pcm.duplicate().order(ByteOrder.nativeOrder())
        var i = us * hz / 1_000_000
        val paso = canales * if (flotante) 4 else 2
        while (b.remaining() >= paso) {
            var s = 0f
            repeat(canales) { s += if (flotante) b.getFloat() else b.getShort() / 32768f }
            muestras[(i++ and (ANILLO - 1L)).toInt()] = s / canales
        }
    }

    /** Fuerza de cada banda, de graves a agudos y de 0 a 1, en lo que suena en este instante. */
    fun bandas(salida: FloatArray, ahora: Long = System.nanoTime()) {
        val us = donde + (ahora - cuando).coerceIn(0, 100_000_000) / 1000
        val fin = us * hz / 1_000_000
        for (i in 0 until VENTANA) { re[i] = muestras[((fin - VENTANA + i) and (ANILLO - 1L)).toInt()] * suavizado[i]; im[i] = 0f }
        fourier(re, im)
        var mayor = PISO
        var desde = 45.0
        val razon = Math.pow(14_000 / desde, 1.0 / salida.size)
        for (k in salida.indices) {
            val a = (desde * VENTANA / hz).toInt().coerceIn(1, VENTANA / 2 - 1)
            val z = (desde * razon * VENTANA / hz).toInt().coerceIn(a, VENTANA / 2 - 1)
            var p = 0f
            for (j in a..z) p = maxOf(p, re[j] * re[j] + im[j] * im[j])
            // Los agudos traen menos fuerza: se compensan para que toda la rueda se mueva.
            val db = (10 * log10(p / (VENTANA * VENTANA / 16f) + 1e-12)).toFloat() + 22f * k / salida.size
            salida[k] = db
            mayor = maxOf(mayor, db)
            desde *= razon
        }
        techo = if (mayor > techo) mayor else maxOf(PISO, techo - .06f) // una canción suave también llena la rueda
        for (k in salida.indices) salida[k] = (1 + (salida[k] - techo) / 34f).coerceIn(0f, 1f).let { it * it }
    }

    private const val PISO = -42f
}

/** Transformada rápida de Fourier, en el mismo sitio. El tamaño debe ser potencia de 2. */
internal fun fourier(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
        j = j xor bit
        if (i < j) { re[i] = re[j].also { re[j] = re[i] }; im[i] = im[j].also { im[j] = im[i] } }
    }
    var largo = 2
    while (largo <= n) {
        val a = -2 * PI / largo
        val pr = cos(a).toFloat(); val pi = sin(a).toFloat()
        for (i in 0 until n step largo) {
            var wr = 1f; var wi = 0f
            for (k in i until i + largo / 2) {
                val m = k + largo / 2
                val xr = re[m] * wr - im[m] * wi; val xi = re[m] * wi + im[m] * wr
                re[m] = re[k] - xr; im[m] = im[k] - xi; re[k] += xr; im[k] += xi
                wr = (wr * pr - wi * pi).also { wi = wr * pi + wi * pr }
            }
        }
        largo = largo shl 1
    }
}
