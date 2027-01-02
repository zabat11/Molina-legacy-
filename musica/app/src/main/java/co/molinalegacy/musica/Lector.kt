package co.molinalegacy.musica

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri

/** Sonido sin comprimir: los canales van intercalados. */
class Pcm(val datos: ShortArray, val hz: Int, val canales: Int) { val cuadros get() = datos.size / canales }

/** Abre una canción para mirarle pedazos, sin reproducirla. */
class Lector(ctx: Context, uri: Uri) : AutoCloseable {
    private val ex = MediaExtractor()
    private val codec: MediaCodec
    private var usado = false

    init {
        try {
            ex.setDataSource(ctx, uri, null)
            val n = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            ex.selectTrack(n)
            val f = ex.getTrackFormat(n)
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!)
            try { codec.configure(f, null, null, 0); codec.start() } catch (e: Exception) { codec.release(); throw e }
        } catch (e: Exception) { ex.release(); throw e }
    }

    /**
     * Lo que hay entre esos microsegundos. Con [exacto] recorre el archivo desde el principio, sin saltar:
     * en muchos MP3 los saltos caen corridos.
     */
    fun tramo(desde: Long, hasta: Long, exacto: Boolean = false): Pcm? {
        val limite = System.nanoTime() + 20_000_000_000
        if (!exacto) ex.seekTo(desde, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        else while (ex.sampleTime in 0 until desde - 100_000) if (!ex.advance()) break // un poco antes: los primeros cuadros salen incompletos
        if (usado) codec.flush()
        usado = true
        var hz = 0; var canales = 0
        var datos = ShortArray(0); var n = 0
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
                if (f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return null
                hz = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); canales = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                datos = ShortArray(((hasta - desde) * hz / 1_000_000 + 1).toInt() * canales)
            }
            val b = codec.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
            val salta = if (n > 0) 0 else ((desde - info.presentationTimeUs).coerceAtLeast(0) * hz / 1_000_000 * canales).coerceAtMost(b.remaining().toLong()).toInt()
            b.position(salta)
            val caben = minOf(b.remaining(), datos.size - n)
            b.get(datos, n, caben); n += caben
            codec.releaseOutputBuffer(o, false)
            if (n == datos.size || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return if (n == 0) null else Pcm(datos.copyOf(n - n % canales), hz, canales)
    }

    override fun close() { runCatching { codec.release() }; ex.release() }
}

const val ANTES_DEL_CORTE = 300_000L

/** El final de la canción, desde un poquito antes del corte para poder empalmarlo sin que se note. */
fun leerCola(ctx: Context, uri: Uri, corteMs: Long, segundos: Int): Cola? = runCatching {
    Lector(ctx, uri).use { it.tramo(corteMs * 1000 - ANTES_DEL_CORTE, corteMs * 1000 + segundos * 1_000_000L, exacto = true) }?.let { Cola(it, (ANTES_DEL_CORTE * it.hz / 1_000_000).toInt()) }
}.getOrNull()

/** Oye ocho pedazos repartidos por la canción: basta para saber qué tan duro suena. */
fun medir(ctx: Context, uri: Uri, duracionMs: Long): Float? = runCatching {
    Lector(ctx, uri).use { l -> sonoridad((0 until 8).mapNotNull { i -> val d = duracionMs * (8 + i * 11) * 10; l.tramo(d, d + 4_000_000) }) }
}.getOrNull()
