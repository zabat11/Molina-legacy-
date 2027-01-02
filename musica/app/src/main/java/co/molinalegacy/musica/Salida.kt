package co.molinalegacy.musica

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val HUELLA = 1024

/**
 * La última parada del sonido antes del parlante: volumen parejo, mezcla entre canciones, ecualizador y limitador.
 * Si no hay nada que hacer, lo deja pasar intacto. También le cuenta al [Oido] qué sale y por dónde va.
 */
@OptIn(UnstableApi::class)
class Salida(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var hz = 44_100
    private var canales = 0
    private var tipo = C.ENCODING_INVALID
    private val flotante get() = tipo == C.ENCODING_PCM_FLOAT
    private val sirve get() = canales > 0 && (tipo == C.ENCODING_PCM_16BIT || flotante)

    private var lista: ByteBuffer? = null // ya trabajado; se ofrece hasta que quepa todo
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

    private class Mezcla(val cola: Cola, val desde: Int, val fuerza: Float, val segundos: Int) { var van = 0L }
    private var mezcla: Mezcla? = null
    private var resto: ByteBuffer? = null

    private fun meta() = if (adelantadoEn == Mesa.vuelta) Mesa.fuerzaSiguiente else Mesa.fuerza

    override fun configure(formato: Format, tamano: Int, salidas: IntArray?) {
        // Al mezclar no se recortan los bordes: caerían en la mitad del empalme.
        super.configure(if (Mesa.sonido.cruce > 0 && formato.encoderDelay + formato.encoderPadding > 0) formato.buildUpon().setEncoderDelay(0).setEncoderPadding(0).build() else formato, tamano, salidas)
        canales = formato.channelCount; tipo = formato.pcmEncoding
        if (formato.sampleRate > 0) { hz = formato.sampleRate; Oido.formato(hz) }
    }

    /** Lo que llegue de aquí en adelante es de la canción siguiente. */
    override fun handleDiscontinuity() {
        super.handleDiscontinuity()
        if (oidos == 0L) return
        val seg = Mesa.sonido.cruce
        val cola = tomarCola()
        mezcla = if (cola != null && seg > 0) Mezcla(cola, empalme(cola), g, seg) else null
        adelantadoEn = Mesa.vuelta
        g = meta()
        oidos = 0
    }

    private fun tomarCola() = Mesa.cola?.takeIf { it !== usada && adelantadoEn != Mesa.vuelta }?.also { usada = it }

    override fun handleBuffer(pcm: ByteBuffer, us: Long, cuantos: Int): Boolean {
        if (!sirve) return super.handleBuffer(pcm, us, cuantos)
        val b = lista ?: trabajar(pcm).also {
            lista = it
            hasta = us + it.remaining() / (canales * if (flotante) 4L else 2L) * 1_000_000 / hz
            Oido.oir(it, us, canales, flotante)
        }
        if (!super.handleBuffer(b, us, cuantos)) return false
        lista = null
        pcm.position(pcm.limit())
        return true
    }

    private fun trabajar(pcm: ByteBuffer): ByteBuffer {
        val s = Mesa.sonido
        val cuadros = pcm.remaining() / (canales * if (flotante) 4 else 2)
        val n = cuadros * canales
        val quieto = mezcla == null && !s.cambiaTono && limitador.quieto && abs(meta() - 1) < .001f && abs(g - 1) < .001f
        if (quieto && s.cruce == 0) { oidos += cuadros; return pcm }
        if (x.size < n) x = FloatArray(n)
        val b = pcm.duplicate().order(ByteOrder.nativeOrder())
        for (i in 0 until n) x[i] = if (flotante) b.getFloat() else b.getShort() / 32768f
        for (i in maxOf(0, cuadros - HUELLA) until cuadros) huella[((oidos + i) % HUELLA).toInt()] = mono(x, i)
        oidos += cuadros
        if (quieto) return pcm
        pasar(x, cuadros)
        return escribir(x, n)
    }

    private fun mono(a: FloatArray, i: Int): Float { var s = 0f; for (c in 0 until canales) s += a[i * canales + c]; return s / canales }

    private fun pasar(x: FloatArray, cuadros: Int) {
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
        if (m != null && m.van >= m.segundos.toLong() * hz) mezcla = null
        val s = Mesa.sonido
        if (s.cambiaTono) { if (eq?.sonido !== s || eq?.hz != hz || eq?.canales != canales) eq = Ecualizador(s, hz, canales, eq); eq!!.pasar(x, cuadros) } else eq = null
        limitador.pasar(x, cuadros, canales, hz)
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
        for (i in 0 until n) if (flotante) propio.putFloat(x[i]) else propio.putShort(Math.round(x[i].coerceIn(-1f, 1f) * 32767).toShort())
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
    private fun limpiar() { lista = null; resto = null; mezcla = null; usada = null; adelantadoEn = -1; oidos = 0; g = Mesa.fuerza }
}

@OptIn(UnstableApi::class)
class Fabrica(ctx: Context) : DefaultRenderersFactory(ctx) {
    override fun buildAudioSink(ctx: Context, flotante: Boolean, velocidad: Boolean): AudioSink? = super.buildAudioSink(ctx, flotante, velocidad)?.let(::Salida)
}
