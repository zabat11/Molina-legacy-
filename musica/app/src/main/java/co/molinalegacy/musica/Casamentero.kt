package co.molinalegacy.musica

import android.content.Context
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Decide qué pedazo de la canción que sigue se asoma en la que suena, dónde y cómo.
 * Si las dos llevan un ritmo parecido y sus tonos combinan, se ponen a compás y suenan juntas, como hace un DJ.
 */

/** El pulso de un pedazo: cada cuánto cae el golpe, dónde cae el primero de un compás y qué tan claro es. */
class Pulso(val segundos: Double, val primero: Double, val claridad: Double) { val bpm get() = 60 / segundos }

/** El tono: de 0 a 11 los mayores desde do y de 12 a 23 los menores. [seguro] va de 0 a 1. */
class Tono(val cual: Int, val seguro: Double)

private const val PASO = 110 // una centésima de segundo
private const val LENTO = 11_025

internal fun aMono(p: Pcm): FloatArray {
    val junta = (p.hz / LENTO).coerceAtLeast(1)
    return FloatArray(p.cuadros / junta) { i -> var s = 0f; for (k in i * junta * p.canales until (i + 1) * junta * p.canales) s += p.datos[k]; s / (junta * p.canales * 32768f) }
}
private fun hzLento(p: Pcm) = p.hz.toDouble() / (p.hz / LENTO).coerceAtLeast(1)

/** Cuánto sonido nuevo aparece en cada centésima, en todo y solo en los bajos: los golpes salen como picos. */
private fun ataques(x: FloatArray): Pair<FloatArray, FloatArray> {
    val n = 512
    val re = FloatArray(n); val im = FloatArray(n); var antes = FloatArray(n / 2); var ahora = FloatArray(n / 2)
    val v = FloatArray(n) { (.5 - .5 * cos(2 * PI * it / n)).toFloat() }
    val bajos = FloatArray(maxOf(0, (x.size - n) / PASO))
    val o = FloatArray(bajos.size) { t ->
        for (i in 0 until n) { re[i] = x[t * PASO + i] * v[i]; im[i] = 0f }
        fourier(re, im)
        var s = 0f; var g = 0f
        for (k in 1 until n / 2) { ahora[k] = ln(1 + 20 * sqrt(re[k] * re[k] + im[k] * im[k])); val d = ahora[k] - antes[k]; if (d > 0) { s += d; if (k < 8) g += d } }
        antes = ahora.also { ahora = antes }
        if (t > 0) bajos[t] = g
        if (t == 0) 0f else s
    }
    return golpes(o) to golpes(bajos)
}

/** Quita lo que es parejo; quedan los golpes, con promedio 1. */
private fun golpes(o: FloatArray): FloatArray {
    val suma = DoubleArray(o.size + 1); for (i in o.indices) suma[i + 1] = suma[i] + o[i]
    val r = FloatArray(o.size) { i -> val a = maxOf(0, i - 25); val z = minOf(o.size, i + 26); maxOf(0f, (o[i] - (suma[z] - suma[a]) / (z - a)).toFloat()) }
    val media = r.average().toFloat()
    return if (media < 1e-4f) FloatArray(o.size) else FloatArray(o.size) { r[it] / media }
}

/** Busca el ritmo. Con [conocido] (segundos por golpe) solo busca dónde cae. */
fun pulso(p: Pcm, conocido: Double? = null): Pulso? {
    val (todo, bajos) = ataques(aMono(p))
    // El bombo manda: los platillos muchas veces van a contratiempo.
    val o = FloatArray(todo.size) { todo[it] + 1.5f * bajos[it] }
    val porSeg = hzLento(p) / PASO
    if (o.size < porSeg * 6) return null
    val media = o.average()
    if (media < 1e-4) return null
    val s = FloatArray(o.size) { i -> (o[maxOf(0, i - 1)] + 2 * o[i] + o[minOf(o.size - 1, i + 1)]) / 4 }
    fun en(t: Double): Float { val i = t.toInt(); return if (i < 0 || i + 1 >= s.size) 0f else (s[i] + (s[i + 1] - s[i]) * (t - i)).toFloat() }
    fun rejilla(cada: Double, fase: Double): Double { var t = fase; var v = 0.0; var n = 0; while (t < s.size - 1) { v += en(t); n++; t += cada }; return v / n }

    val aprox = if (conocido != null) listOf(conocido * porSeg) else {
        val largos = (porSeg * 60 / 180).toInt()..(porSeg * 60 / 62).toInt()
        fun parecido(l: Int): Double { if (l >= s.size / 2) return 0.0; var v = 0.0; for (i in 0 until s.size - l) v += s[i] * s[i + l]; return v / (s.size - l) }
        largos.sortedByDescending { l -> (parecido(l) + .6 * parecido(l * 2) + .4 * parecido(l * 4)) * Math.exp(-.5 * (log2(60 * porSeg / l / 105) / .9).pow(2)) }.take(3).map { it.toDouble() }
    }
    var mejor = 0.0; var cada = 0.0; var fase = 0.0
    for (c in aprox) {
        val rango = if (conocido != null) listOf(c) else (-20..20).map { c * (1 + it * .0012) }
        for (q in rango) { var f = 0.0; while (f < q) { val v = rejilla(q, f); if (v > mejor) { mejor = v; cada = q; fase = f }; f += .5 } }
    }
    if (mejor == 0.0) return null
    // El comienzo del compás es donde más pesa el golpe.
    val uno = (0..3).maxByOrNull { rejilla(cada * 4, fase + it * cada) } ?: 0
    // Cada pico queda marcado a media ventana de donde cayó el golpe.
    return Pulso(cada / porSeg, (fase + uno * cada) / porSeg + 256 / hzLento(p), mejor / s.average())
}

private val MAYOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
private val MENOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.6, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

/** En qué tono está, comparando las notas que más suenan con las de cada escala (Krumhansl y Kessler). */
fun tono(p: Pcm): Tono? {
    val x = aMono(p); val n = 4096; val hz = hzLento(p)
    val notas = DoubleArray(12); val re = FloatArray(n); val im = FloatArray(n)
    var t = 0
    while (t + n <= x.size) {
        for (i in 0 until n) { re[i] = x[t + i] * (.5 - .5 * cos(2 * PI * i / n)).toFloat(); im[i] = 0f }
        fourier(re, im)
        val m = DoubleArray(n / 2) { sqrt((re[it] * re[it] + im[it] * im[it]).toDouble()) }
        val este = DoubleArray(12)
        for (k in (90 * n / hz).toInt()..minOf(n / 2 - 2, (1500 * n / hz).toInt())) if (m[k] > m[k - 1] && m[k] >= m[k + 1]) este[Math.floorMod((12 * log2(k * hz / n / 261.6256)).roundToInt(), 12)] += m[k]
        val total = este.sum(); if (total > 0) for (i in 0 until 12) notas[i] += sqrt(este[i] / total)
        t += n / 2
    }
    if (notas.sum() == 0.0) return null
    fun iguala(perfil: DoubleArray, desde: Int): Double {
        val a = notas.average(); val b = perfil.average(); var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in 0 until 12) { val u = notas[(i + desde) % 12] - a; val w = perfil[i] - b; ab += u * w; aa += u * u; bb += w * w }
        return ab / sqrt(aa * bb + 1e-12)
    }
    val (cual, r) = (0 until 24).map { it to iguala(if (it < 12) MAYOR else MENOR, it % 12) }.maxBy { it.second }
    return Tono(cual, r.coerceIn(0.0, 1.0))
}

/** Mismo tono, su relativo o el vecino por quintas: son los que no chocan. */
fun combinan(a: Int, b: Int): Boolean {
    fun enMayor(t: Int) = if (t < 12) t else (t - 12 + 3) % 12
    val d = Math.floorMod((enMayor(a) - enMayor(b)) * 7, 12) // pasos en el círculo de quintas
    return d == 0 || (a < 12) == (b < 12) && (d == 1 || d == 11)
}
internal fun subir(t: Int, semitonos: Int) = t / 12 * 12 + Math.floorMod(t % 12 + semitonos, 12)

/** Cómo llevar la segunda al ritmo y al tono de la primera; null si no pegan. */
class Acople(val velocidad: Double, val semitonos: Int)

fun acople(pa: Pulso?, pb: Pulso?, ta: Tono?, tb: Tono?): Acople? {
    if (pa == null || pb == null || ta == null || tb == null) return null
    if (minOf(pa.claridad, pb.claridad) < CLARO || minOf(ta.seguro, tb.seguro) < SEGURO) return null
    val v = listOf(.5, 1.0, 2.0).map { pb.segundos / pa.segundos * it }.minBy { abs(it - 1) }
    if (abs(v - 1) > .07) return null // más que eso ya se oye raro
    val s = listOf(0, 1, -1).firstOrNull { combinan(ta.cual, subir(tb.cual, it)) } ?: return null
    return Acople(v, s)
}
internal const val CLARO = 3.0
internal const val SEGURO = .6

/** Cambia la velocidad sin cambiar el tono, o al revés. */
@OptIn(UnstableApi::class)
internal fun estirar(p: Pcm, velocidad: Double, semitonos: Int): Pcm {
    if (abs(velocidad - 1) < .0005 && semitonos == 0) return p
    val sonic = SonicAudioProcessor().apply { setSpeed(velocidad.toFloat()); setPitch(2.0.pow(semitonos / 12.0).toFloat()); configure(AudioProcessor.AudioFormat(p.hz, p.canales, C.ENCODING_PCM_16BIT)); flush() }
    val sale = java.io.ByteArrayOutputStream()
    fun recoger() { val b = sonic.output; val r = ByteArray(b.remaining()); b.get(r); sale.write(r) }
    var i = 0
    while (i < p.datos.size) {
        val n = minOf(8192 * p.canales, p.datos.size - i)
        val b = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder()); b.asShortBuffer().put(p.datos, i, n)
        sonic.queueInput(b); recoger(); i += n
    }
    sonic.queueEndOfStream(); while (!sonic.isEnded) recoger()
    val s = ByteBuffer.wrap(sale.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
    return Pcm(ShortArray(s.remaining()).also(s::get), p.hz, p.canales)
}

/** El pedazo más fuerte de la canción, que casi siempre es el coro, en segundos. [f] trae un valor cada medio segundo. */
fun mejorPedazo(f: FloatArray, largo: Int): Double {
    val n = largo * 2
    fun media(a: Int, z: Int): Double { var s = 0.0; for (i in maxOf(0, a) until z) s += f[i]; return s / (z - maxOf(0, a)).coerceAtLeast(1) }
    val rango = (f.size * 20 / 100)..(f.size * 75 / 100 - n)
    if (rango.isEmpty()) return f.size / 8.0
    return rango.maxBy { a -> val m = media(a, a + n); m + .35 * (m - media(a - 16, a)) } / 2.0
}

/** Cerca de la mitad, donde la canción esté más tranquila. */
fun mejorMomento(f: FloatArray, largo: Int): Double {
    val n = largo * 2; val total = f.indexOfLast { it > -45f } + 1
    val rango = (total * 42 / 100)..minOf(total * 56 / 100, total - n * 2)
    if (rango.isEmpty()) return total / 4.0
    return rango.minBy { a -> var s = 0.0; for (i in a until a + n) s += f[i]; s / n + abs(a - total / 2.0) / total * 25 } / 2.0
}

/** Arma el adelanto con un pedazo de cada canción. [a] empieza en [aDesde] segundos de la que suena; el momento y el pedazo buscados están 2 s adentro. */
fun armarAdelanto(a: Pcm, aDesde: Double, b: Pcm, largo: Int): Adelanto {
    val pa = pulso(a); val pb = pulso(b)
    fun corta(p: Pcm, ini: Double, seg: Double): Pcm { val i = (ini * p.hz).roundToInt().coerceIn(0, p.cuadros); return Pcm(p.datos.copyOfRange(i * p.canales, minOf(p.cuadros, i + (seg * p.hz).roundToInt()) * p.canales), p.hz, p.canales) }
    fun fuerza(p: Pcm): Double { var s = 0.0; for (v in p.datos) s += v.toDouble() * v; return sqrt(s / p.datos.size.coerceAtLeast(1)) }
    fun golpe(p: Pulso?, cerca: Double): Double = if (p == null || p.claridad < CLARO) cerca else { val c = p.segundos * 4; p.primero + Math.round((cerca - p.primero) / c).coerceAtLeast(0) * c }
    fun hecho(f: Pcm, en: Double, juntas: Boolean) = Adelanto(f, ((aDesde + en) * 1_000_000).toLong(), juntas, (fuerza(corta(a, en, largo.toDouble())) / fuerza(f).coerceAtLeast(1.0)).coerceIn(.35, 2.0).toFloat())

    val ac = acople(pa, pb, tono(a), tono(b))
    if (ac != null && pa != null) {
        val e = estirar(b, ac.velocidad, ac.semitonos)
        // Se vuelve a escuchar ya estirada: ahí sí se sabe dónde cae cada golpe.
        val pe = pulso(e, pa.segundos)
        if (pe != null && pe.claridad >= CLARO * .85) {
            val compases = (largo / (pa.segundos * 4)).roundToInt().coerceAtLeast(2)
            val f = corta(e, golpe(pe, 2.0), compases * 4 * pa.segundos)
            if (f.cuadros >= 6 * f.hz) return hecho(sinBajos(f), golpe(pa, 2.0), true)
        }
    }
    return hecho(corta(b, golpe(pb, 2.0), largo.toDouble()), 2.0, false)
}

/** Dos bajos a la vez se enredan: queda el de la canción que está sonando. */
private fun sinBajos(p: Pcm): Pcm {
    val w = 2 * PI * 160 / p.hz; val c = cos(w); val al = kotlin.math.sin(w) / (2 * .7071)
    val f = Filtro((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al, p.canales)
    return Pcm(ShortArray(p.datos.size) { f.pasar(p.datos[it].toDouble(), it % p.canales).roundToInt().coerceIn(-32768, 32767).toShort() }, p.hz, p.canales)
}

/** La voz suena igual de duro que la canción en ese punto; como la canción se agacha, se entiende. */
fun armarFrase(voz: Pcm, debajo: Pcm, donde: Double): Adelanto {
    fun fuerza(p: Pcm): Double { var s = 0.0; for (v in p.datos) s += v.toDouble() * v; return sqrt(s / p.datos.size.coerceAtLeast(1)) }
    return Adelanto(voz, (donde * 1_000_000).toLong(), false, (fuerza(debajo) / fuerza(voz).coerceAtLeast(1.0)).coerceIn(.5, 2.2).toFloat(), true)
}

class Casamentero(private val ctx: Context) {
    private val curvas = LruCache<String, FloatArray>(60)

    private fun curva(i: MediaItem, l: Lector) = curvas[i.clave] ?: l.fuerzas().also { curvas.put(i.clave, it) }

    /** La frase número [n], puesta cerca de la mitad, donde la canción esté más tranquila. */
    fun frase(suena: MediaItem, n: Int): Adelanto? {
        val voz = ctx.assets.openFd(archivoDeFrase(n)).use { a -> Lector { it.setDataSource(a.fileDescriptor, a.startOffset, a.length) }.use { it.tramo(0, 15_000_000) } } ?: return null
        val largo = voz.cuadros / voz.hz + 2
        return Lector(ctx, suena.localConfiguration!!.uri).use { l ->
            val f = curva(suena, l)
            if (f.size < 120) return null
            val d = mejorMomento(f, largo)
            l.tramo((d * 1_000_000).toLong(), ((d + largo) * 1_000_000).toLong())?.let { armarFrase(voz, it, d) }
        }
    }

    fun adelanto(suena: MediaItem, sigue: MediaItem, largo: Int): Adelanto? {
        fun pedazo(i: MediaItem, donde: (FloatArray) -> Double): Pair<Pcm, Double>? = Lector(ctx, i.localConfiguration!!.uri).use { l ->
            val f = curva(i, l)
            if (f.size < 120) return null
            val d = (donde(f) - 2).coerceAtLeast(0.0)
            l.tramo((d * 1_000_000).toLong(), ((d + largo + 8) * 1_000_000).toLong(), exacto = true)?.let { it to d }
        }
        val (b, _) = pedazo(sigue) { mejorPedazo(it, largo) } ?: return null
        val (a, desde) = pedazo(suena) { mejorMomento(it, largo) } ?: return null
        return armarAdelanto(a, desde, b, largo)
    }
}
