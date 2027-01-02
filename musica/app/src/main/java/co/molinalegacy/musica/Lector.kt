package co.molinalegacy.musica

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlin.math.sqrt

/** Sonido sin comprimir: los canales van intercalados. */
class Pcm(val datos: ShortArray, val hz: Int, val canales: Int) { val cuadros get() = datos.size / canales }

/** Abre una canción para mirarle pedazos, sin reproducirla. */
class Lector(abrir: (MediaExtractor) -> Unit) : AutoCloseable {
    constructor(ctx: Context, uri: Uri) : this({ it.setDataSource(ctx, uri, null) })

    private val ex = MediaExtractor()
    private val codec: MediaCodec
    private var usado = false

    init {
        try {
            abrir(ex)
            val n = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            ex.selectTrack(n)
            val f = ex.getTrackFormat(n)
            // Sin recortar el relleno del comienzo: así cada punto cae en el mismo sitio que en el reproductor.
            for (k in listOf("encoder-delay", "encoder-padding")) if (f.containsKey(k)) f.setInteger(k, 0)
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            try { codec.configure(f, null, null, 0); codec.start() } catch (e: Exception) { codec.release(); throw e }
        } catch (e: Exception) { ex.release(); throw e }
    }

    /**
     * Lo que hay entre esos microsegundos. Con [exacto] recorre el archivo desde el principio, sin saltar:
     * en muchos MP3 los saltos caen corridos.
     */
    fun tramo(desde: Long, hasta: Long, exacto: Boolean = false): Pcm? {
        if (!exacto) ex.seekTo(desde, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        else { if (usado) ex.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); while (ex.sampleTime in 0 until desde - 100_000) if (!ex.advance()) break } // un poco antes: los primeros cuadros salen incompletos
        var hz = 0; var canales = 0
        var datos = ShortArray(0); var n = 0
        decodificar(hasta) { b, us, h, c ->
            if (hz == 0) { hz = h; canales = c; datos = ShortArray(((hasta - desde) * hz / 1_000_000 + 1).toInt() * canales) }
            val salta = if (n > 0) 0 else ((desde - us).coerceAtLeast(0) * hz / 1_000_000 * canales).coerceAtMost(b.remaining().toLong()).toInt()
            b.position(salta)
            val caben = minOf(b.remaining(), datos.size - n)
            b.get(datos, n, caben); n += caben
            n < datos.size
        }
        return if (n == 0) null else Pcm(datos.copyOf(n - n % canales), hz, canales)
    }

    /** Qué tan fuerte suena cada medio segundo de toda la canción, en decibeles. */
    fun fuerzas(): FloatArray {
        val l = ArrayList<Float>(); var suma = 0.0; var van = 0
        ex.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        decodificar(Long.MAX_VALUE - 1_000_000) { b, _, hz, canales ->
            while (b.remaining() >= canales) {
                val v = b.get() / 32768.0; b.position(b.position() + canales - 1)
                suma += v * v
                if (++van == hz / 2) { l += (10 * kotlin.math.log10(suma / van + 1e-7)).toFloat(); suma = 0.0; van = 0 }
            }
            true
        }
        return l.toFloatArray()
    }

    private fun decodificar(hasta: Long, cada: (java.nio.ShortBuffer, us: Long, hz: Int, canales: Int) -> Boolean) {
        val limite = System.nanoTime() + 30_000_000_000
        if (usado) codec.flush()
        usado = true
        var hz = 0; var canales = 0
        var entrada = true
        val info = MediaCodec.BufferInfo()
        while (System.nanoTime() < limite) {
            if (entrada) codec.dequeueInputBuffer(5_000).let { i ->
                if (i < 0) return@let
                val t = ex.sampleTime
                val largo = if (t < 0 || t > hasta + 200_000) -1 else ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                if (largo < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); entrada = false }
                else { codec.queueInputBuffer(i, 0, largo, t, 0); ex.advance() }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o < 0) continue
            if (hz == 0) {
                val f = codec.outputFormat
                if (f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return
                hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); canales = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            val b = codec.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
            val sigue = cada(b, info.presentationTimeUs, hz, canales)
            codec.releaseOutputBuffer(o, false)
            if (!sigue || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }

    override fun close() { runCatching { codec.release() }; ex.release() }
}

const val ANTES_DEL_CORTE = 300_000L

/** El final de la canción, desde un poquito antes del corte para poder empalmarlo sin que se note. */
fun leerCola(ctx: Context, uri: Uri, corteMs: Long, segundos: Int): Cola? = runCatching {
    val desde = (corteMs * 1000 - 20_000_000).coerceAtLeast(0)
    Lector(ctx, uri).use { it.tramo(desde, corteMs * 1000 + segundos * 1_000_000L, exacto = true) }?.let { armarCola(it, desde, corteMs * 1000, segundos - 1) }
}.getOrNull()

/** Busca dónde se acaba de verdad la música: muchas canciones traen segundos de silencio al final. */
fun armarCola(p: Pcm, desdeUs: Long, corteUs: Long, cruce: Int): Cola {
    val paso = p.hz / 20
    val golpes = FloatArray(p.cuadros / paso) { b -> var s = 0.0; for (i in b * paso * p.canales until (b + 1) * paso * p.canales) { val v = p.datos[i] / 32768.0; s += v * v }; sqrt(s / (paso * p.canales)).toFloat() }
    val piso = maxOf(.003f, (golpes.maxOrNull() ?: 0f) * .03f)
    val fin = ((golpes.indexOfLast { it > piso } + 1) * paso).let { if (it == 0) p.cuadros else it }
    fun cuadro(us: Long) = ((us - desdeUs) * p.hz / 1_000_000).toInt()
    // Nunca después de donde el reproductor la corta; antes sí, si lo que sigue es silencio.
    val corte = minOf(cuadro(corteUs), fin - cruce * p.hz).coerceAtLeast(minOf(cuadro(desdeUs + ANTES_DEL_CORTE), p.cuadros))
    val a = (corte - (ANTES_DEL_CORTE * p.hz / 1_000_000).toInt()).coerceAtLeast(0)
    return Cola(Pcm(p.datos.copyOfRange(a * p.canales, p.cuadros * p.canales), p.hz, p.canales), corte - a, if (corte < cuadro(corteUs) - p.hz / 10) desdeUs + corte * 1_000_000L / p.hz else Long.MAX_VALUE, fin - a)
}

/** Oye ocho pedazos repartidos por la canción: basta para saber qué tan duro suena. */
fun medir(ctx: Context, uri: Uri, duracionMs: Long): Float? = runCatching {
    Lector(ctx, uri).use { l -> sonoridad((0 until 8).mapNotNull { i -> val d = duracionMs * (8 + i * 11) * 10; l.tramo(d, d + 4_000_000) }) }
}.getOrNull()
