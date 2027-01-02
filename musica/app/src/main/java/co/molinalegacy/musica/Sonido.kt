package co.molinalegacy.musica

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

val tonos = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
const val TOPE_DB = 12f
const val TOPE_CRUCE = 12
const val CRUCE_DE_FABRICA = 6
val ADELANTOS = 8..20
/** Cada cuántas canciones habla la voz, según lo que escoja. Nunca en dos seguidas. */
val CADA = listOf(0, 8, 4, 2)

val preajustes = listOf(
    "Plano" to listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0), "Más bajos" to listOf(6, 6, 5, 3, 1, 0, 0, 0, 0, 0), "Voz clara" to listOf(-4, -3, -2, 0, 2, 4, 4, 3, 1, 0),
    "Regional" to listOf(3, 4, 3, 1, 0, 1, 3, 4, 3, 2), "Salsa" to listOf(3, 3, 2, 0, 1, 2, 3, 4, 4, 3), "Urbano" to listOf(7, 6, 4, 1, -1, 0, 1, 2, 3, 3),
    "Rap" to listOf(5, 5, 3, 2, -1, 1, 3, 2, 2, 2), "Rock" to listOf(5, 4, 2, 0, -1, 0, 2, 4, 5, 5), "Electrónica" to listOf(6, 5, 2, 0, -2, 1, 1, 3, 5, 6),
    "Acústica" to listOf(3, 3, 2, 1, 1, 1, 2, 3, 3, 2), "Noche" to listOf(-5, -4, -2, 0, 1, 2, 1, -1, -3, -4),
).map { (n, l) -> n to l.map { it.toFloat() } }

/** Cómo quiere oír la música. */
data class Sonido(
    val activo: Boolean = false,
    val bandas: List<Float> = List(tonos.size) { 0f },
    /** Refuerzo de bajos, de 0 a 1. */
    val bajos: Float = 0f,
    /** Segundos en que se mezclan el final de una canción y el comienzo de la otra; 0 es sin mezcla. */
    val cruce: Int = 0,
    val parejo: Boolean = false,
    /** Segundos de la canción siguiente que se asoman a mitad de la que suena; 0 es ninguno. */
    val adelanto: Int = 0,
    /** Cada cuánto habla la voz de Molina Legacy: 0 nunca, 1 poquito, 2 normal, 3 seguido. */
    val locucion: Int = 0,
) {
    val cambiaTono get() = activo && (bajos > 0 || bandas.any { it != 0f })

    fun aTexto(): String = JSONObject().put("activo", activo).put("bandas", JSONArray(bandas.map { it.toDouble() })).put("bajos", bajos.toDouble()).put("cruce", cruce).put("parejo", parejo).put("adelanto", adelanto).put("locucion", locucion).put("v", 2).toString()

    companion object {
        fun deTexto(texto: String?): Sonido {
            val o = runCatching { JSONObject(texto!!) }.getOrNull() ?: return Sonido(cruce = CRUCE_DE_FABRICA, locucion = 2)
            val b = o.optJSONArray("bandas")
            fun n(v: Double, a: Float, z: Float) = if (v.isNaN()) 0f else v.toFloat().coerceIn(a, z)
            return Sonido(
                o.optBoolean("activo"), List(tonos.size) { n(b?.optDouble(it, 0.0) ?: 0.0, -TOPE_DB, TOPE_DB) },
                n(o.optDouble("bajos", 0.0), 0f, 1f), // Hasta la 2.2 la mezcla venía apagada y quedaba un hueco entre canciones.
                o.optInt("cruce").coerceIn(0, TOPE_CRUCE).let { if (it == 0 && o.optInt("v") < 2) CRUCE_DE_FABRICA else it }, o.optBoolean("parejo"),
                o.optInt("adelanto").let { if (it == 0) 0 else it.coerceIn(ADELANTOS) }, o.optInt("locucion", 2).coerceIn(0, CADA.lastIndex),
            )
        }
    }
}

/**
 * El final de una canción ya decodificado. [corte] es el cuadro donde se supone que el reproductor la dejó y [fin] donde se acaba la música.
 * [cortaUs] es el punto de la canción donde hay que dejarla antes, porque lo que sigue es silencio.
 */
class Cola(val pcm: Pcm, val corte: Int, val cortaUs: Long = Long.MAX_VALUE, val fin: Int = pcm.cuadros)

/** Un pedazo de la canción que sigue, listo para asomarse en [enUs] de la que suena: las dos [juntas], o la que suena de fondo. También puede ser la [voz] de Molina Legacy. */
class Adelanto(val pcm: Pcm, val enUs: Long, val juntas: Boolean, val fuerza: Float, val voz: Boolean = false)

/** Lo que el reproductor necesita saber para dar el sonido. Lo escriben las pantallas y el servicio; lo lee el hilo del audio. */
object Mesa {
    @Volatile var sonido = Sonido(); private set
    /** Volumen de la canción que se oye y de la que sigue. */
    @Volatile var fuerza = 1f
    @Volatile var fuerzaSiguiente = 1f
    @Volatile var cola: Cola? = null
    @Volatile var adelanto: Adelanto? = null
    /** El último que de verdad empezó a sonar. */
    @Volatile var asomado: Adelanto? = null
    /** Sube cuando la canción cambia de verdad en el parlante. */
    @Volatile var vuelta = 0
    /** Canciones a las que no se les pudo leer el final: esas no se cortan. */
    val sinCola: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    var alCambiar: ((antes: Sonido) -> Unit)? = null

    fun cargar(ctx: Context) { sonido = Sonido.deTexto(ctx.getSharedPreferences("sonido", Context.MODE_PRIVATE).getString("sonido", null)) }

    fun poner(ctx: Context, s: Sonido) {
        val antes = sonido
        sonido = s
        ctx.getSharedPreferences("sonido", Context.MODE_PRIVATE).edit().putString("sonido", s.aTexto()).apply()
        alCambiar?.invoke(antes)
    }
}

/** Filtro de segundo orden. Las fórmulas son las clásicas de Robert Bristow-Johnson. */
class Filtro(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, canales: Int) {
    private val b0 = b0 / a0; private val b1 = b1 / a0; private val b2 = b2 / a0; private val a1 = a1 / a0; private val a2 = a2 / a0
    private val z1 = DoubleArray(canales); private val z2 = DoubleArray(canales)

    fun pasar(x: Double, c: Int): Double {
        val y = b0 * x + z1[c]
        z1[c] = b1 * x - a1 * y + z2[c]
        z2[c] = b2 * x - a2 * y
        return y
    }

    fun heredar(f: Filtro) { if (f.z1.size == z1.size) { f.z1.copyInto(z1); f.z2.copyInto(z2) } }

    companion object {
        fun campana(hz: Int, tono: Double, db: Double, canales: Int): Filtro {
            val a = 10.0.pow(db / 40); val w = 2 * PI * tono / hz; val al = sin(w) / (2 * 1.41); val c = cos(w)
            return Filtro(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a, canales)
        }

        fun graves(hz: Int, tono: Double, db: Double, canales: Int): Filtro {
            val a = 10.0.pow(db / 40); val w = 2 * PI * tono / hz; val c = cos(w); val s = 2 * sqrt(a) * sin(w) / 2 * sqrt(2.0)
            return Filtro(a * (a + 1 - (a - 1) * c + s), 2 * a * (a - 1 - (a + 1) * c), a * (a + 1 - (a - 1) * c - s), a + 1 + (a - 1) * c + s, -2 * (a - 1 + (a + 1) * c), a + 1 + (a - 1) * c - s, canales)
        }
    }
}

class Ecualizador(val sonido: Sonido, val hz: Int, val canales: Int, anterior: Ecualizador?) {
    private val filtros = buildList {
        sonido.bandas.forEachIndexed { i, db -> if (db != 0f && tonos[i] < hz * .45) add(i to Filtro.campana(hz, tonos[i].toDouble(), db.toDouble(), canales)) }
        if (sonido.bajos > 0) add(-1 to Filtro.graves(hz, 95.0, 10.0 * sonido.bajos, canales))
    }
    // Deja espacio para lo que se sube; lo que falte lo cuida el limitador.
    private val antes = 10.0.pow(-maxOf(0f, sonido.bandas.max(), sonido.bajos * 10) * .5 / 20)

    init { if (anterior?.canales == canales && anterior.hz == hz) filtros.forEach { (i, f) -> anterior.filtros.firstOrNull { it.first == i }?.let { f.heredar(it.second) } } }

    fun pasar(x: FloatArray, cuadros: Int) {
        for (c in 0 until canales) {
            var i = c
            repeat(cuadros) { var v = x[i] * antes; for (k in filtros.indices) v = filtros[k].second.pasar(v, c); x[i] = v.toFloat(); i += canales }
        }
    }
}

/** Baja lo justo cuando algo se pasaría del máximo, en vez de dejarlo saturar. */
class Limitador {
    private var g = 1f
    private var curva = FloatArray(0)
    val quieto get() = g > .9999f

    fun pasar(x: FloatArray, cuadros: Int, canales: Int, hz: Int) {
        if (curva.size < cuadros) curva = FloatArray(cuadros)
        for (i in 0 until cuadros) { var p = 0f; for (c in 0 until canales) p = maxOf(p, abs(x[i * canales + c])); curva[i] = if (p > TOPE) TOPE / p else 1f }
        val baja = 1f / (hz * .003f)
        for (i in cuadros - 2 downTo 0) curva[i] = minOf(curva[i], curva[i + 1] + baja)
        val sube = 1f / (hz * .25f)
        for (i in 0 until cuadros) { g = minOf(curva[i], g + sube); for (c in 0 until canales) x[i * canales + c] *= g }
    }

    private companion object { const val TOPE = .98f }
}

// --- Volumen parejo ---

private const val META = -14.0
/** Lo que se le sube o baja a una canción según lo duro que suena. Sin medir todavía, se supone una grabación moderna. */
fun fuerzaPara(volumen: Float?): Float = 10.0.pow((META - (volumen ?: -9f)).coerceIn(-12.0, 5.0) / 20).toFloat()

/** Qué tan duro se oye, en LUFS, como lo miden las emisoras (norma ITU BS.1770). Null si es puro silencio. */
fun sonoridad(tramos: List<Pcm>): Float? {
    val bloques = ArrayList<Double>()
    for (p in tramos) {
        val k = tan(PI * 1681.974450955533 / p.hz); val vh = 10.0.pow(3.999843853973347 / 20); val vb = vh.pow(.4996667741545416); val q = .7071752369554196
        val k2 = tan(PI * 38.13547087602444 / p.hz); val q2 = .5003270373238773
        val alto = Filtro(vh + vb * k / q + k * k, 2 * (k * k - vh), vh - vb * k / q + k * k, 1 + k / q + k * k, 2 * (k * k - 1), 1 - k / q + k * k, p.canales)
        val bajo = Filtro(1.0, -2.0, 1.0, 1.0, 2 * (k2 * k2 - 1) / (1 + k2 / q2 + k2 * k2), (1 - k2 / q2 + k2 * k2) / (1 + k2 / q2 + k2 * k2), p.canales)
        val paso = p.hz / 10
        val decimas = DoubleArray(p.cuadros / paso)
        for (d in decimas.indices) {
            var s = 0.0
            for (i in d * paso until (d + 1) * paso) for (c in 0 until p.canales) { val v = bajo.pasar(alto.pasar(p.datos[i * p.canales + c] / 32768.0, c), c); s += v * v }
            decimas[d] = s / paso * if (p.canales == 1) 2 else 1 // un solo canal suena por los dos parlantes
        }
        for (d in 0..decimas.size - 4) bloques += (decimas[d] + decimas[d + 1] + decimas[d + 2] + decimas[d + 3]) / 4
    }
    fun lufs(e: Double) = -.691 + 10 * log10(e)
    val suenan = bloques.filter { it > 0 && lufs(it) > -70 }
    if (suenan.isEmpty()) return null
    val piso = lufs(suenan.average()) - 10
    return lufs(suenan.filter { lufs(it) > piso }.average()).toFloat()
}
