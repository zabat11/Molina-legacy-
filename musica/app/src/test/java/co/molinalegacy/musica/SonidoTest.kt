package co.molinalegacy.musica

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
class SonidoTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @After fun limpiar() { Mesa.alCambiar = null; Mesa.poner(app, Sonido()); Mesa.cola = null; Mesa.fuerza = 1f; Mesa.fuerzaSiguiente = 1f }

    private fun tono(hz: Int, f: Double, amp: Double, seg: Double, canales: Int) = Pcm(ShortArray((hz * seg).toInt() * canales) { (sin(2 * PI * f * (it / canales) / hz) * amp * 32767).toInt().toShort() }, hz, canales)
    private fun db(f: Double, s: Sonido): Double {
        val x = FloatArray(44100 * 2) { (sin(2 * PI * f * (it / 2) / 44100) * .1).toFloat() }
        Ecualizador(s, 44100, 2, null).pasar(x, 44100)
        return 20 * log10(x.drop(44100).maxOf { abs(it) } / .1)
    }

    @Test fun `cada tono sube lo que dice`() {
        fun solo(i: Int, v: Float) = Sonido(true, List(10) { if (it == i) v else 0f })
        assertEquals(3.0, db(1000.0, solo(5, 6f)), .2) // sube 6 y deja 3 de espacio
        assertEquals(-3.0, db(60.0, solo(5, 6f)), .3)
        assertEquals(-8.0, db(125.0, solo(2, -8f)), .3)
        assertEquals(5.0, db(35.0, Sonido(true, bajos = 1f)), .8); assertEquals(-5.0, db(3000.0, Sonido(true, bajos = 1f)), .3)
        assertFalse(Sonido(true).cambiaTono); assertTrue(preajustes.all { it.second.size == 10 })
    }

    @Test fun `el limitador no deja saturar`() {
        val x = FloatArray(8820 * 2) { (sin(2 * PI * 200 * (it / 2) / 44100) * if (it > 8820) 2.5 else .3).toFloat() }
        val l = Limitador(); l.pasar(x, 8820, 2, 44100)
        assertTrue(x.all { abs(it) <= .981f }); assertEquals(.3f, x.take(6000).max(), .01f); assertFalse(l.quieto)
    }

    @Test fun `mide el volumen como la norma`() {
        assertEquals(0f, sonoridad(listOf(tono(48000, 997.0, 1.0, 5.0, 2)))!!, .1f)
        assertEquals(-20f, sonoridad(listOf(tono(44100, 997.0, .1, 5.0, 2)))!!, .1f)
        assertEquals("el silencio del comienzo no cuenta", -20f, sonoridad(listOf(Pcm(ShortArray(44100 * 10), 44100, 2), tono(44100, 997.0, .1, 5.0, 1)))!!, .1f)
        assertNull(sonoridad(listOf(Pcm(ShortArray(88200), 44100, 2))))
        assertEquals(.5f, fuerzaPara(-8f), .01f); assertEquals(1f, fuerzaPara(-14f), .001f); assertEquals(1.778f, fuerzaPara(-30f), .01f)
    }

    @Test fun `va y vuelve`() {
        val s = Sonido(true, List(10) { it - 4f }, .5f, 6, true)
        assertEquals(s, Sonido.deTexto(s.aTexto())); assertEquals(Sonido(), Sonido.deTexto("x")); assertEquals(12f, Sonido.deTexto("""{"bandas":[99],"cruce":80}""").bandas[0])
    }

    // --- Con el reproductor verdadero y un parlante de mentira que lo anota todo ---

    private inner class Parlante {
        val oido = java.io.ByteArrayOutputStream()
        private var va = 0L; private var inicio = -1L; private var acabo = false; private var pv = PlaybackParameters.DEFAULT
        private var bytes = 4
        private var sono = 0.0; private var antes = 0L; private var suena = false
        /** Cuadros que ya salieron: según el reloj de la prueba, 5 veces más rápido. */
        private fun sonados(): Double { val t = android.os.SystemClock.elapsedRealtimeNanos(); if (suena && antes > 0) sono = minOf(va.toDouble() / bytes, sono + (t - antes) * 5e-9 * HZ); antes = t; return sono }
        val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, m, a ->
            when (m.name) {
                "supportsFormat" -> (a[0] as Format).sampleMimeType == MimeTypes.AUDIO_RAW && (a[0] as Format).pcmEncoding == C.ENCODING_PCM_16BIT
                "getFormatSupport" -> if ((a[0] as Format).sampleMimeType == MimeTypes.AUDIO_RAW) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED
                "getFormatOffloadSupport" -> androidx.media3.exoplayer.audio.AudioOffloadSupport.DEFAULT_UNSUPPORTED
                "configure" -> { bytes = (a[0] as Format).channelCount * 2; null }
                "play" -> { sonados(); suena = true; null }
                "pause" -> { sonados(); suena = false; null }
                "handleBuffer" -> if (va / bytes - sonados() > HZ) false else { val b = (a[0] as ByteBuffer); if (inicio < 0) inicio = a[1] as Long; val r = ByteArray(b.remaining()); b.get(r); oido.write(r); va += r.size; true }
                "getCurrentPositionUs" -> if (inicio < 0) Long.MIN_VALUE else inicio + (sonados() * 1_000_000 / HZ).toLong()
                "playToEndOfStream" -> { acabo = true; null }
                "isEnded" -> inicio < 0 || acabo && sonados() >= va / bytes
                "hasPendingData" -> inicio >= 0 && sonados() < va / bytes
                "flush", "reset" -> { inicio = -1; va = 0; sono = 0.0; acabo = false; null }
                "getPlaybackParameters" -> pv
                "getSkipSilenceEnabled" -> false
                "getAudioTrackBufferSizeUs" -> 250_000L
                "getAudioAttributes" -> null
                else -> if (m.returnType == Boolean::class.java) false else null
            }
        } as AudioSink
        fun cuadros(): ShortArray { val b = ByteBuffer.wrap(oido.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); return ShortArray(b.remaining()).also(b::get) }
    }

    private val HZ = 8000
    private fun ruido(semilla: Long, seg: Int) = Random(semilla).let { r -> ShortArray(HZ * seg) { (r.nextGaussian() * 3000).toInt().coerceIn(-15000, 15000).toShort() } }
    private fun archivo(d: ShortArray): File {
        val b = ByteBuffer.allocate(44 + d.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + d.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(HZ).putInt(HZ * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(d.size * 2)
        d.forEach { b.putShort(it) }
        return File.createTempFile("son", ".wav").apply { writeBytes(b.array()); deleteOnExit() }
    }

    private fun tocar(canciones: List<ShortArray>, volumen: Map<Int, Float> = emptyMap(), corrido: Int = 0, conPlayer: (ExoPlayer) -> Unit = {}): ShortArray {
        val p = Parlante()
        val player = ExoPlayer.Builder(app, object : DefaultRenderersFactory(app) { override fun buildAudioSink(c: android.content.Context, f: Boolean, v: Boolean) = Salida(p.sink) }).build()
        val archivos = canciones.map(::archivo)
        val t = Tecnico(app, player, Barajador(player, emptyMap()), Memoria(app, null), { u, _ -> volumen[archivos.indexOfFirst { it.path == u.path }] }, { u, corte, seg ->
            val d = canciones[archivos.indexOfFirst { it.path == u.path }]; val a = (corte * HZ / 1000 - HZ * 3 / 10).toInt()
            Cola(Pcm(d.copyOfRange(a, minOf(d.size, a + HZ * 3 / 10 + seg * HZ)), HZ, 1), HZ * 3 / 10 + corrido)
        })
        player.addListener(t)
        player.setMediaItems(canciones.mapIndexed { i, d -> cancion(i + 1L, "C$i", dur = d.size * 1000L / HZ).copy(uri = Uri.fromFile(archivos[i])).aItem().conCruce() })
        player.prepare(); conPlayer(player)
        val limite = System.currentTimeMillis() + 15_000
        fun rodar(hasta: () -> Boolean) { while (!hasta() && System.currentTimeMillis() < limite) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10)); Thread.sleep(1) } }
        rodar { player.playbackState == Player.STATE_READY && (Mesa.sonido.cruce == 0 || Mesa.cola != null) }
        player.play()
        rodar { player.playbackState == Player.STATE_ENDED || (player.pauseAtEndOfMediaItems && !player.playWhenReady) }
        assertTrue("no acabó", player.playbackState == Player.STATE_ENDED || player.pauseAtEndOfMediaItems)
        t.cerrar(); player.release()
        return p.cuadros()
    }

    @Test fun `sin ajustes el sonido sale identico`() {
        val a = ruido(1, 46); val b = ruido(2, 46)
        assertArrayEquals(a + b, tocar(listOf(a, b)))
    }

    /** El final de la primera sigue en el punto exacto, bajando, mientras la segunda sube; y la última suena completa. */
    @Test fun `mezcla el final con el comienzo sin salto`() {
        Mesa.poner(app, Sonido(cruce = 4))
        val a = ruido(1, 46); val b = ruido(2, 46)
        val s = tocar(listOf(a, b), corrido = 37) // aunque el corte venga corrido lo encuentra
        val corte = s.size - b.size
        assertTrue("$corte", abs(corte - 42 * HZ) <= HZ / 20)
        for (i in 0 until corte) assertEquals("$i", a[i].toInt(), s[i].toInt())
        var error = 0.0
        for (i in 0 until 4 * HZ) { val t = i / (4.0 * HZ); val e = (if (corte + i < a.size) a[corte + i] else 0) * kotlin.math.cos(t * PI / 2) + b[i] * sin(t * PI / 2); error = maxOf(error, abs(e - s[corte + i])) }
        assertTrue("error $error", error < 6)
        for (i in 4 * HZ + 10 until b.size) assertEquals("$i", b[i].toInt(), s[corte + i].toInt())
    }

    @Test fun `al apagarse en esta cancion la deja terminar completa`() {
        Mesa.poner(app, Sonido(cruce = 4))
        val a = ruido(1, 46)
        assertArrayEquals(a, tocar(listOf(a, ruido(2, 46))) { it.pauseAtEndOfMediaItems = true })
    }

    @Test fun `empareja el volumen de cada cancion`() {
        Mesa.poner(app, Sonido(parejo = true))
        val a = ruido(1, 46); val b = ruido(2, 46)
        val s = tocar(listOf(a, b), mapOf(0 to -8f, 1 to -14f))
        fun fuerza(x: ShortArray, d: Int, n: Int) = sqrt((d until d + n).sumOf { x[it].toDouble() * x[it] } / n)
        assertEquals(.5, fuerza(s, 30 * HZ, HZ * 10) / fuerza(a, 30 * HZ, HZ * 10), .02)
        assertEquals(1.0, fuerza(s, a.size + 30 * HZ, HZ * 10) / fuerza(b, 30 * HZ, HZ * 10), .02)
    }

    @Test fun `cambiar la mezcla no revuelve el aleatorio`() {
        val player = ExoPlayer.Builder(app).build(); val b = Barajador(player, emptyMap()); player.addListener(b)
        val t = Tecnico(app, player, b, Memoria(app, null), { _, _ -> null }, { _, _, _ -> null })
        player.shuffleModeEnabled = true
        player.setMediaItems((1L..12L).map { cancion(it, "C$it").aItem() }, 4, 0)
        fun orden(): List<Int> = buildList { val l = player.currentTimeline; var i = l.getFirstWindowIndex(true); while (i != C.INDEX_UNSET) { add(i); i = l.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true) } }
        val antes = orden()
        Mesa.poner(app, Sonido(cruce = 5))
        assertEquals(antes, orden()); assertEquals(4, player.currentMediaItemIndex)
        assertEquals(11, (0 until 12).count { player.getMediaItemAt(it).clippingConfiguration.endPositionMs == 195_000L })
        Mesa.poner(app, Sonido()); assertEquals(antes, orden())
        t.cerrar(); player.release()
    }
}
