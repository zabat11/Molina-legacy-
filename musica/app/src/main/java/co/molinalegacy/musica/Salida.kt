package co.molinalegacy.musica

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val HUELLA = 1024
private val NADA: ByteBuffer = ByteBuffer.allocateDirect(0)

/**
 * La última parada del sonido antes del parlante: volumen parejo, mezcla entre canciones, ecualizador y limitador.
 * Si no hay nada que hacer, lo deja pasar intacto. También le cuenta al [Oido] qué sale y por dónde va.
 */
@OptIn(UnstableApi::class)
class Salida(sink: AudioSink) : ForwardingAudioSink(sink) {
    /** Como llega el sonido de cada canción. */
    private var entraHz = 44_100
    private var entran = 0
    /**
     * Como sale. No cambia mientras la música siga de corrido: si cambiara, Android tendría que cerrar el parlante
     * y volverlo a abrir, y eso se oye como un corte entre canciones.
     */
    private var hz = 44_100
    private var canales = 0
    private var fija = false
    private var remuestreo: Remuestreo? = null
    private var tipo = C.ENCODING_INVALID
    private val flotante get() = tipo == C.ENCODING_PCM_FLOAT
    private val sirve get() = entran > 0 && (tipo == C.ENCODING_PCM_16BIT || flotante)

    private var lista: ByteBuffer? = null // ya trabajado; se ofrece hasta que quepa todo
    private var listaUs = 0L
    private var propio = ByteBuffer.allocateDirect(0)
    private var x = FloatArray(0)
    private var eq: Ecualizador? = null
    private val limitador = Limitador()
    private var g = Mesa.fuerza

    /** Lo último que sonó, para empalmar el final en el punto exacto. */
    private val huella = FloatArray(HUELLA)
    private var oidos = 0L
    private var adelantadoEn = -1 // el reproductor va unas décimas adelante de lo que se oye
    private var usada: Cola? = null
    private var hasta = 0L

    private var desfase = 0L // para saber por qué punto de la canción va
    private var cortando = false
    private var cabeza = 0L // cuadros de silencio del comienzo que todavía se pueden saltar
    private var salto = false // si usted corrió la canción, el punto exacto ya no es de fiar

    private class Mezcla(val cola: Cola, val desde: Int, val fuerza: Float, val segundos: Float) { var van = 0L }
    private var mezcla: Mezcla? = null
    private var resto: ByteBuffer? = null

    private class Asomo(val que: Adelanto, val juntas: Boolean) { var van = 0L; var seVa = 1f }
    private var asomo: Asomo? = null

    private fun meta() = if (adelantadoEn == Mesa.vuelta) Mesa.fuerzaSiguiente else Mesa.fuerza

    override fun setOutputStreamOffsetUs(us: Long) { desfase = us; super.setOutputStreamOffsetUs(us) }

    override fun configure(formato: Format, tamano: Int, salidas: IntArray?) {
        entran = formato.channelCount; tipo = formato.pcmEncoding
        if (!sirve) { super.configure(formato, tamano, salidas); return }
        entraHz = formato.sampleRate
        if (!fija || (entran > 2 || canales > 2) && entran != canales) { hz = entraHz; canales = maxOf(2, entran) }
        remuestreo = if (entraHz == hz) null else remuestreo?.takeIf { it.de == entraHz && it.a == hz && it.canales == canales } ?: Remuestreo(entraHz, hz, canales)
        // Al mezclar no se recortan los bordes: caerían en la mitad del empalme.
        fun borde(n: Int) = if (Mesa.sonido.cruce > 0) 0 else (n.toLong() * hz / entraHz).toInt()
        val igual = entran == canales && entraHz == hz
        super.configure(
            if (igual && borde(1) == 1) formato else formato.buildUpon().setSampleRate(hz).setChannelCount(canales).setEncoderDelay(borde(formato.encoderDelay)).setEncoderPadding(borde(formato.encoderPadding)).build(),
            tamano, if (igual) salidas else null,
        )
        Oido.formato(hz)
    }

    /** Lo que llegue de aquí en adelante es de la canción siguiente. */
    override fun handleDiscontinuity() {
        super.handleDiscontinuity()
        if (oidos == 0L) return
        val seg = Mesa.sonido.cruce
        val cola = tomarCola()
        mezcla = if (cola != null && seg > 0) { val d = empalme(cola); Mezcla(cola, d, g, ((cola.fin - d).toFloat() / cola.pcm.hz).coerceIn(.3f, seg.toFloat())) } else null
        adelantadoEn = Mesa.vuelta
        g = meta()
        oidos = 0; cortando = false; asomo = null; salto = false
        cabeza = if (seg > 0) entraHz * 12L else 0
    }

    private fun tomarCola() = Mesa.cola?.takeIf { it !== usada && adelantadoEn != Mesa.vuelta }?.also { usada = it }

    override fun handleBuffer(pcm: ByteBuffer, us: Long, cuantos: Int): Boolean {
        if (!sirve) return super.handleBuffer(pcm, us, cuantos)
        fija = true
        val b = lista ?: trabajar(pcm, us).also {
            lista = it
            hasta = listaUs + it.remaining() / (canales * if (flotante) 4L else 2L) * 1_000_000 / hz
            Oido.oir(it, listaUs, canales, flotante)
        }
        if (b.hasRemaining() && !super.handleBuffer(b, listaUs, cuantos)) return false
        lista = null
        pcm.position(pcm.limit())
        return true
    }

    private fun trabajar(pcm: ByteBuffer, us: Long): ByteBuffer {
        listaUs = us
        val s = Mesa.sonido
        var cuadros = pcm.remaining() / (entran * if (flotante) 4 else 2)
        val desde = us - desfase
        if (oidos == 0L && mezcla == null && desde > 1_000_000) salto = true
        val deEsta = adelantadoEn != Mesa.vuelta
        // El silencio del final no se espera: se corta donde de verdad se acaba la música.
        val corte = if (deEsta) Mesa.cola?.takeIf { it !== usada }?.cortaUs ?: Long.MAX_VALUE else Long.MAX_VALUE
        var quedan = cuadros
        if (cortando) quedan = 0
        else if (corte >= desde && corte < desde + cuadros * 1_000_000L / entraHz) { cortando = true; quedan = ((corte - desde) * entraHz / 1_000_000).toInt() }
        val adelanto = if (deEsta) Mesa.adelanto else null
        val quieto = mezcla == null && asomo == null && adelanto == null && cabeza == 0L && !cortando && remuestreo == null && entran == canales &&
            !s.cambiaTono && limitador.quieto && abs(meta() - 1) < .001f && abs(g - 1) < .001f
        if (quieto && s.cruce == 0) { oidos += cuadros; return pcm }

        val n = cuadros * canales
        if (x.size < n) x = FloatArray(n)
        val b = pcm.duplicate().order(ByteOrder.nativeOrder())
        fun lee() = if (flotante) b.getFloat() else b.getShort() / 32768f
        if (entran == canales) for (i in 0 until n) x[i] = lee() else for (i in 0 until cuadros) { val v = lee(); x[i * 2] = v; x[i * 2 + 1] = v }

        var ini = 0
        if (cabeza > 0) {
            while (ini < quedan && (0 until canales).all { abs(x[ini * canales + it]) < .004f }) ini++
            cabeza = if (ini < quedan) 0 else (cabeza - ini).coerceAtLeast(0)
        }
        cuadros = quedan - ini
        if (cuadros <= 0) return NADA
        if (ini > 0) { x.copyInto(x, 0, ini * canales, quedan * canales); listaUs += ini * 1_000_000L / entraHz }
        for (i in maxOf(0, cuadros - HUELLA) until cuadros) huella[((oidos + i) % HUELLA).toInt()] = mono(x, i)
        oidos += cuadros
        if (quieto) return pcm
        val r = remuestreo
        val y = if (r == null) x else r.pasar(x, cuadros).also { cuadros = r.cuadros }
        pasar(y, cuadros, adelanto, desde + ini * 1_000_000L / entraHz)
        return escribir(y, cuadros * canales)
    }

    private fun mono(a: FloatArray, i: Int): Float { var s = 0f; for (c in 0 until canales) s += a[i * canales + c]; return s / canales }

    private fun pasar(x: FloatArray, cuadros: Int, adelanto: Adelanto? = null, desde: Long = 0) {
        asomar(x, cuadros, adelanto, desde)
        val meta = meta()
        val paso = 1f / (hz * .15f)
        val m = mezcla
        for (i in 0 until cuadros) {
            g += (meta - g) * paso
            var sube = g
            if (m != null) { val t = m.van.toFloat() / (m.segundos * hz); sube *= if (t >= 1) 1f else sin(t * PI / 2).toFloat() }
            for (c in 0 until canales) x[i * canales + c] *= sube
            if (m != null) sumar(m, x, i)
        }
        if (abs(meta - g) < .0005f) g = meta
        if (m != null && m.van >= (m.segundos * hz).toLong()) mezcla = null
        val s = Mesa.sonido
        if (s.cambiaTono) { if (eq?.sonido !== s || eq?.hz != hz || eq?.canales != canales) eq = Ecualizador(s, hz, canales, eq); eq!!.pasar(x, cuadros) } else eq = null
        limitador.pasar(x, cuadros, canales, hz)
    }

    /** A mitad de la canción se asoma un pedazo de la que sigue. */
    private fun asomar(x: FloatArray, cuadros: Int, adelanto: Adelanto?, desde: Long) {
        var i = 0
        if (asomo == null) {
            if (adelanto == null) return
            val faltan = (adelanto.enUs - desde) * hz / 1_000_000
            if (faltan !in 0 until cuadros) return
            i = faltan.toInt(); asomo = Asomo(adelanto, adelanto.juntas && !salto); Mesa.asomado = adelanto
        }
        val a = asomo ?: return
        val p = a.que.pcm
        val voz = a.que.voz
        val rampa = hz * if (voz) .7f else 1f
        // A la voz se le deja aire antes y después, mientras la música baja y sube.
        val aire = if (voz) rampa.toLong() else 0L
        val largo = p.cuadros.toLong() * hz / p.hz + 2 * aire
        fun suave(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        while (i < cuadros) {
            if (a.van >= largo || a.seVa <= 0f) { asomo = null; return }
            if (adelanto !== a.que) a.seVa -= 2f / hz // ya no es la que sigue: se retira sin brusquedad
            val entra = suave(a.van / rampa); val sale = suave((largo - a.van) / rampa)
            // La otra entra apenas la que suena ya se agachó.
            val otra = if (voz) a.seVa else (if (a.juntas) entra else suave((a.van - rampa * .35f) / rampa)) * sale * a.seVa
            val esta = entra * sale * a.seVa
            val baja = 1 - esta * if (a.juntas) .25f else if (voz) .7f else .82f
            val sube = otra * a.que.fuerza * if (a.juntas) .8f else 1f
            val donde = (a.van - aire).toDouble() * p.hz / hz
            for (c in 0 until canales) x[i * canales + c] = x[i * canales + c] * baja + muestra(p, donde, c) * sube
            a.van++; i++
        }
    }

    private fun sumar(m: Mezcla, x: FloatArray, i: Int) {
        val t = m.van.toFloat() / (m.segundos * hz)
        if (t < 1) {
            val p = m.cola.pcm
            val donde = m.desde + m.van.toDouble() * p.hz / hz
            val baja = m.fuerza * cos(t * PI / 2).toFloat()
            for (c in 0 until canales) x[i * canales + c] += muestra(p, donde, c) * baja
        }
        m.van++
    }

    /** Un punto de la cola, aunque venga a otra velocidad o con otros canales. */
    private fun muestra(p: Pcm, donde: Double, c: Int): Float {
        val i = donde.toInt()
        if (i < 0 || i >= p.cuadros) return 0f
        val f = (donde - i).toFloat()
        fun en(k: Int): Float = when {
            canales == 1 && p.canales > 1 -> (p.datos[k * p.canales] + p.datos[k * p.canales + 1]) / 65536f
            else -> p.datos[k * p.canales + minOf(c, p.canales - 1)] / 32768f
        }
        return if (f == 0f) en(i) else en(i) * (1 - f) + en(minOf(i + 1, p.cuadros - 1)) * f
    }

    /** Busca en la cola el sonido que acaba de pasar y devuelve el cuadro que le sigue. */
    private fun empalme(cola: Cola): Int {
        val p = cola.pcm
        if (oidos < HUELLA) return cola.corte
        val h = FloatArray(HUELLA) { huella[((oidos + it) % HUELLA).toInt()] }
        val eh = h.sumOf { (it * it).toDouble() }
        if (eh < 1e-4) return cola.corte
        val m = FloatArray(p.cuadros.coerceAtMost(cola.corte * 2)) { i -> var s = 0f; for (c in 0 until p.canales) s += p.datos[i * p.canales + c]; s / p.canales / 32768f }
        var mejor = 0.0; var donde = cola.corte
        for (fin in HUELLA..m.size) {
            var xy = 0f; var yy = 0f
            for (k in 0 until HUELLA step 2) { val v = m[fin - HUELLA + k]; xy += h[k] * v; yy += v * v }
            val r = if (yy < 1e-6f) 0.0 else xy / sqrt(yy * eh / 2)
            if (r > mejor + 1e-4) { mejor = r; donde = fin }
        }
        return if (mejor > .8) donde else cola.corte
    }

    private fun escribir(x: FloatArray, n: Int): ByteBuffer {
        val bytes = n * if (flotante) 4 else 2
        if (propio.capacity() < bytes) propio = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        propio.clear()
        for (i in 0 until n) if (flotante) propio.putFloat(x[i]) else propio.putShort(Math.round(x[i] * 32768).coerceIn(-32768, 32767).toShort())
        propio.flip()
        return propio
    }

    /** Si no sigue nada, el final de la última canción se toca completo. */
    override fun playToEndOfStream() {
        if (resto != null) return
        val cola = if (sirve && oidos > 0) tomarCola() else null
        if (cola == null) { super.playToEndOfStream(); return }
        val desde = empalme(cola)
        val cuadros = ((cola.pcm.cuadros - desde).toLong() * hz / cola.pcm.hz).toInt()
        if (cuadros <= 0) { super.playToEndOfStream(); return }
        val y = FloatArray(cuadros * canales)
        for (i in 0 until cuadros) for (c in 0 until canales) y[i * canales + c] = muestra(cola.pcm, desde + i.toDouble() * cola.pcm.hz / hz, c)
        pasar(y, cuadros)
        resto = escribir(y, y.size)
        Oido.oir(resto!!, hasta, canales, flotante)
        bombear()
    }

    private fun bombear() {
        val r = resto ?: return
        val listo = try { super.handleBuffer(r, hasta, 1) } catch (e: Exception) { true }
        if (listo) { resto = null; runCatching { super.playToEndOfStream() } }
    }

    override fun isEnded(): Boolean { bombear(); return resto == null && super.isEnded() }
    override fun hasPendingData(): Boolean { bombear(); return resto != null || super.hasPendingData() }

    override fun getCurrentPositionUs(termino: Boolean): Long {
        bombear()
        return super.getCurrentPositionUs(termino && resto == null).also { if (it != AudioSink.CURRENT_POSITION_NOT_SET) Oido.va(it) }
    }

    override fun flush() { limpiar(); super.flush() }
    override fun reset() { limpiar(); super.reset() }
    private fun limpiar() { lista = null; fija = false; remuestreo = remuestreo?.let { Remuestreo(it.de, it.a, it.canales) }; cortando = false; cabeza = 0; salto = false; asomo = null; resto = null; mezcla = null; usada = null; adelantadoEn = -1; oidos = 0; g = Mesa.fuerza }
}

@OptIn(UnstableApi::class)
class Fabrica(ctx: Context) : DefaultRenderersFactory(ctx) {
    override fun buildAudioSink(ctx: Context, flotante: Boolean, velocidad: Boolean): AudioSink? = Salida(
        DefaultAudioSink.Builder(ctx).setEnableFloatOutput(flotante).setEnableAudioTrackPlaybackParams(velocidad)
            // Más de medio segundo listo por adelantado: alcanza para pasar de una canción a la otra sin quedarse corto.
            .setAudioTrackBufferSizeProvider(DefaultAudioTrackBufferSizeProvider.Builder().setMinPcmBufferDurationUs(600_000).setMaxPcmBufferDurationUs(900_000).build()).build(),
    )
}

/** Cambia la velocidad de muestreo sin que se note (filtro sinc con ventana). Guarda el hilo entre un pedazo y otro. */
class Remuestreo(val de: Int, val a: Int, val canales: Int) {
    private val arriba: Int; private val abajo: Int
    init { var p = de; var q = a; while (q != 0) { val t = p % q; p = q; q = t }; arriba = a / p; abajo = de / p }
    private val corte = minOf(1.0, a.toDouble() / de) * .96
    private val lado = kotlin.math.ceil(16 / corte).toInt()
    private val filtro = FloatArray(arriba * lado * 2).also { f ->
        for (fase in 0 until arriba) {
            var suma = 0.0
            for (k in 0 until lado * 2) {
                val t = k - lado + 1 - fase.toDouble() / arriba
                val v = (if (abs(t) < 1e-9) corte else sin(PI * corte * t) / (PI * t)) * (.42 + .5 * cos(PI * t / lado) + .08 * cos(2 * PI * t / lado)).let { if (abs(t) >= lado) 0.0 else it }
                f[fase * lado * 2 + k] = v.toFloat(); suma += v
            }
            for (k in 0 until lado * 2) f[fase * lado * 2 + k] /= suma.toFloat()
        }
    }
    private var guardado = FloatArray((lado - 1) * canales)
    private var hay = lado - 1
    private var donde = 0; private var fase = 0
    private var y = FloatArray(0)
    /** Cuántos cuadros salieron la última vez. */
    var cuadros = 0; private set

    fun pasar(x: FloatArray, n: Int): FloatArray {
        if (guardado.size < (hay + n) * canales) guardado = guardado.copyOf((hay + n) * canales)
        x.copyInto(guardado, hay * canales, 0, n * canales); hay += n
        val caben = ((hay.toLong() + 1) * arriba / abajo + 2).toInt() * canales
        if (y.size < caben) y = FloatArray(caben)
        cuadros = 0
        while (donde + lado * 2 <= hay) {
            for (c in 0 until canales) {
                var v = 0f; var j = donde * canales + c; val f = fase * lado * 2
                for (k in 0 until lado * 2) { v += guardado[j] * filtro[f + k]; j += canales }
                y[cuadros * canales + c] = v
            }
            cuadros++
            fase += abajo; donde += fase / arriba; fase %= arriba
        }
        val usados = minOf(donde, hay)
        guardado.copyInto(guardado, 0, usados * canales, hay * canales); hay -= usados; donde -= usados
        return y
    }
}
