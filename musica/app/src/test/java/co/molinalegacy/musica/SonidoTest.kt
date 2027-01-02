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
        assertEquals(s, Sonido.deTexto(s.aTexto())); assertEquals(Sonido(cruce = 6, locucion = 2), Sonido.deTexto("x")); assertEquals(0, Sonido.deTexto(Sonido().aTexto()).locucion); assertEquals(0, Sonido.deTexto(Sonido().aTexto()).cruce)
        assertEquals(6, Sonido.deTexto("""{"cruce":0}""").cruce); assertEquals(4, Sonido.deTexto("""{"cruce":4}""").cruce); assertEquals(12, Sonido.deTexto(Sonido(adelanto = 12).aTexto()).adelanto); assertEquals(12f, Sonido.deTexto("""{"bandas":[99],"cruce":80}""").bandas[0])
    }

    // --- Con el reproductor verdadero y un parlante de mentira que lo anota todo ---

    private inner class Parlante {
        val oido = java.io.ByteArrayOutputStream()
        private var va = 0L; private var inicio = -1L; private var acabo = false; private var pv = PlaybackParameters.DEFAULT
        private var bytes = 4
        val formatos = LinkedHashSet<String>()
        private var sono = 0.0; private var antes = 0L; private var suena = false
        /** Cuadros que ya salieron: según el reloj de la prueba, 5 veces más rápido. */
        private fun sonados(): Double { val t = android.os.SystemClock.elapsedRealtimeNanos(); if (suena && antes > 0) sono = minOf(va.toDouble() / bytes, sono + (t - antes) * 5e-9 * HZ); antes = t; return sono }
        val sink = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, m, a ->
            when (m.name) {
                "supportsFormat" -> (a[0] as Format).sampleMimeType == MimeTypes.AUDIO_RAW && (a[0] as Format).pcmEncoding == C.ENCODING_PCM_16BIT
                "getFormatSupport" -> if ((a[0] as Format).sampleMimeType == MimeTypes.AUDIO_RAW) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED
                "getFormatOffloadSupport" -> androidx.media3.exoplayer.audio.AudioOffloadSupport.DEFAULT_UNSUPPORTED
                "configure" -> { bytes = (a[0] as Format).channelCount * 2; formatos += "${(a[0] as Format).sampleRate}x${(a[0] as Format).channelCount}"; null }
                "play" -> { sonados(); suena = true; null }
                "pause" -> { sonados(); suena = false; null }
                "handleBuffer" -> if (va / bytes - sonados() > HZ) false else { val b = (a[0] as ByteBuffer); if (inicio < 0) inicio = a[1] as Long else { val corrido = (a[1] as Long) - inicio - va / bytes * 1_000_000L / HZ; if (abs(corrido) > 200_000) inicio += corrido }; val r = ByteArray(b.remaining()); b.get(r); oido.write(r); va += r.size; true }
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
        /** El canal izquierdo; el derecho tiene que ser igual, porque las canciones de prueba traen uno solo. */
        fun cuadros(): ShortArray { val b = ByteBuffer.wrap(oido.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); return ShortArray(b.remaining() / 2) { assertEquals(b[it * 2], b[it * 2 + 1]); b[it * 2] } }
    }

    private val HZ = 8000
    private fun ruido(semilla: Long, seg: Int) = Random(semilla).let { r -> ShortArray(HZ * seg) { (r.nextGaussian() * 3000).toInt().coerceIn(-15000, 15000).toShort() } }
    private fun archivo(d: ShortArray, HZ: Int = this.HZ): File {
        val b = ByteBuffer.allocate(44 + d.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + d.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(HZ).putInt(HZ * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(d.size * 2)
        d.forEach { b.putShort(it) }
        return File.createTempFile("son", ".wav").apply { writeBytes(b.array()); deleteOnExit() }
    }

    private fun tocar(canciones: List<ShortArray>, volumen: Map<Int, Float> = emptyMap(), corrido: Int = 0, hz: List<Int> = canciones.map { HZ }, adelanto: Adelanto? = null, formatos: MutableSet<String> = HashSet(), conPlayer: (ExoPlayer) -> Unit = {}): ShortArray {
        val p = Parlante()
        val player = ExoPlayer.Builder(app, object : DefaultRenderersFactory(app) { override fun buildAudioSink(c: android.content.Context, f: Boolean, v: Boolean) = Salida(p.sink) }).build()
        val archivos = canciones.mapIndexed { i, d -> archivo(d, hz[i]) }
        val t = Tecnico(app, player, Barajador(player, emptyMap()), Memoria(app, null), { u, _ -> volumen[archivos.indexOfFirst { it.path == u.path }] }, { u, corte, seg ->
            val k = archivos.indexOfFirst { it.path == u.path }; val d = canciones[k]; val h = hz[k]; val a = (corte - 20_000).toInt() * h / 1000
            armarCola(Pcm(d.copyOfRange(a, minOf(d.size, a + (20 + seg) * h)), h, 1), corte * 1000 - 20_000_000, corte * 1000, seg - 1).let { Cola(it.pcm, it.corte + corrido, it.cortaUs, it.fin) }
        }, { x, _, _ -> adelanto.takeIf { x.mediaId == "1" } }, { x, _ -> adelanto.takeIf { x.mediaId == "1" } })
        player.addListener(t)
        player.setMediaItems(canciones.mapIndexed { i, d -> cancion(i + 1L, "C$i", dur = d.size * 1000L / hz[i]).copy(uri = Uri.fromFile(archivos[i])).aItem().conCruce() })
        player.prepare(); conPlayer(player)
        val limite = System.currentTimeMillis() + 15_000
        fun rodar(hasta: () -> Boolean) { while (!hasta() && System.currentTimeMillis() < limite) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10)); Thread.sleep(1) } }
        rodar { player.playbackState == Player.STATE_READY && (Mesa.sonido.cruce == 0 || Mesa.cola != null) && (adelanto == null || Mesa.adelanto != null) }
        player.play()
        rodar { player.playbackState == Player.STATE_ENDED || (player.pauseAtEndOfMediaItems && !player.playWhenReady) }
        assertTrue("no acabó", player.playbackState == Player.STATE_ENDED || player.pauseAtEndOfMediaItems)
        t.cerrar(); player.release()
        formatos += p.formatos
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

    /** El "stop" entre canciones: tres segundos de silencio al final de una y uno al comienzo de la otra. */
    @Test fun `no deja hueco aunque las canciones traigan silencio`() {
        Mesa.poner(app, Sonido(cruce = 4))
        val a = ruido(1, 46) + ShortArray(HZ * 3); val b = ShortArray(HZ) + ruido(2, 46)
        val s = tocar(listOf(a, b))
        val mudo = (0 until s.size - HZ / 20 step HZ / 20).count { d -> (d until d + HZ / 20).all { abs(s[it].toInt()) < 300 } }
        assertEquals("décimas mudas", 0, mudo)
        assertEquals((46 + 46 - 4).toDouble(), s.size / HZ.toDouble(), .2)
        // Suena parejo durante todo el paso: ni se hunde ni salta.
        fun fuerza(d: Int) = sqrt((d until d + HZ / 2).sumOf { s[it].toDouble() * s[it] } / (HZ / 2))
        for (d in 40 * HZ..48 * HZ step HZ / 2) assertEquals("$d", 3000.0, fuerza(d), 350.0)
    }

    @Test fun `si cambia el formato el parlante no se cierra`() {
        Mesa.poner(app, Sonido())
        val formatos = HashSet<String>()
        fun tonoDe(h: Int) = ShortArray(h * 46) { (sin(2 * PI * 440 * it / h) * 9000).toInt().toShort() }
        val s = tocar(listOf(tonoDe(8000), tonoDe(11025)), hz = listOf(8000, 11025), formatos = formatos)
        assertEquals(setOf("8000x2"), formatos)
        assertEquals(92.0 * HZ, s.size.toDouble(), 60.0)
        val z = s.copyOfRange(60 * HZ, 61 * HZ); assertEquals(880, (1 until z.size).count { (z[it] < 0) != (z[it - 1] < 0) }, 2)
    }
    private fun assertEquals(a: Int, b: Int, d: Int) = assertEquals(a.toDouble(), b.toDouble(), d.toDouble())

    @Test fun `el remuestreo no ensucia`() {
        for ((de, a) in listOf(48000 to 44100, 44100 to 48000, 22050 to 44100)) {
            val r = Remuestreo(de, a, 2); var hecho = 0; var error = 0.0
            val x = FloatArray(de * 2) { (sin(2 * PI * 1000 * (it / 2) / de) * .5).toFloat() }
            var i = 0
            while (i < de) { val n = minOf(777, de - i); val y = r.pasar(x.copyOfRange(i * 2, (i + n) * 2), n); for (k in 0 until r.cuadros) { if (hecho > 200) error = maxOf(error, abs(y[k * 2] - sin(2 * PI * 1000 * hecho / a) * .5)); hecho++ }; i += n }
            assertEquals(a.toDouble(), hecho.toDouble(), 60.0); assertTrue("$de>$a $error", error < .001)
        }
    }

    /** A los 20 s entra el pedazo, la otra baja, y después la canción sigue idéntica. */
    @Test fun `el adelanto entra a la mitad y se va`() {
        Mesa.poner(app, Sonido(adelanto = 8))
        val a = ruido(1, 95); val b = ruido(2, 95); val p = ruido(3, 8)
        val s = tocar(listOf(a, b), adelanto = Adelanto(Pcm(p, HZ, 1), 20_000_000, false, 1f))
        assertEquals(a.size + b.size, s.size)
        for (i in s.indices) if (i < 20 * HZ || i >= 28 * HZ) assertEquals("$i", (if (i < a.size) a[i] else b[i - a.size]).toInt(), s[i].toInt())
        for (i in 22 * HZ until 26 * HZ) assertEquals("$i", a[i] * .18 + p[i - 20 * HZ], s[i].toDouble(), 2.0)
    }

    @Test fun `solo hay adelanto cuando toca`() {
        Mesa.poner(app, Sonido(adelanto = 10))
        val player = ExoPlayer.Builder(app).build(); val b = Barajador(player, emptyMap()); val pedidos = java.util.Collections.synchronizedList(ArrayList<String>())
        val t = Tecnico(app, player, b, Memoria(app, null), { _, _ -> null }, { _, _, _ -> null }, { x, y, _ -> pedidos += "${x.mediaId}>${y.mediaId}"; Adelanto(Pcm(ShortArray(9), HZ, 1), 1, false, 1f) })
        player.addListener(t)
        fun quieto() { Thread.sleep(80); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle() }
        player.setMediaItems((1L..4L).map { cancion(it, "C$it", dur = if (it == 4L) 60_000 else 200_000).aItem() }); quieto()
        assertEquals(listOf("1>2"), pedidos.toList()); assertNotNull(Mesa.adelanto)
        player.removeMediaItem(1); quieto(); assertEquals("1>3", pedidos.last()); assertNotNull(Mesa.adelanto)
        player.repeatMode = Player.REPEAT_MODE_ONE; quieto(); assertNull(Mesa.adelanto)
        player.repeatMode = Player.REPEAT_MODE_OFF; quieto(); assertNotNull(Mesa.adelanto)
        player.seekToNextMediaItem(); quieto(); assertNull("la que sigue es muy corta", Mesa.adelanto)
        val n = pedidos.size
        player.seekToPreviousMediaItem(); quieto(); assertEquals(n + 1, pedidos.size)
        Mesa.poner(app, Sonido()); quieto(); assertNull(Mesa.adelanto)
        t.cerrar(); player.release()
    }

    /** La música se agacha, queda un aire, habla la voz, y la canción vuelve idéntica. */
    @Test fun `la voz entra con aire y se entiende`() {
        app.getSharedPreferences("locucion", 0).edit().clear().commit(); Mesa.asomado = null; Mesa.poner(app, Sonido(locucion = 2))
        val a = ruido(1, 95); val p = ruido(3, 4); val v = Adelanto(Pcm(p, HZ, 1), 20_000_000, false, 1f, true)
        val s = tocar(listOf(a), adelanto = v); val aire = (HZ * .7f).toInt(); val fin = 20 * HZ + p.size + 2 * aire
        assertEquals(a.size, s.size); assertNull("ya habló: no repite al volver a abrir", Locutora(app).frase(2)); assertNull(Mesa.asomado)
        for (i in s.indices) if (i < 20 * HZ || i >= fin) assertEquals("$i", a[i].toInt(), s[i].toInt())
        for (k in p.indices) assertEquals("$k", a[20 * HZ + aire + k] * .3 + p[k], s[20 * HZ + aire + k].toDouble(), 2.0)
        for (i in 1 until aire) assertTrue(abs(s[20 * HZ + i].toInt()) <= abs(a[20 * HZ + i].toInt()) + 1)
    }

    @Test fun `la voz habla cada tantas y no repite`() {
        app.getSharedPreferences("locucion", 0).edit().clear().commit()
        for ((nivel, cada) in listOf(1 to 8, 2 to 4, 3 to 2)) {
            var l = Locutora(app); val hablo = ArrayList<Int>(); val dijo = ArrayList<Int>()
            repeat(cada * 130) { c -> if (c % 7 == 0) l = Locutora(app); assertNull(l.frase(0)); l.frase(nivel)?.let { dijo += it; hablo += c; l.hablo() }; l.paso() }
            assertTrue(hablo.zipWithNext().all { (x, y) -> y - x == cada })
            val resto = if (nivel == 1) dijo else dijo.drop(FRASES) // las tandas se comparten entre niveles
            if (nivel == 1) { assertEquals((1..FRASES).toSet(), resto.take(FRASES).toSet()); assertEquals(1, resto[0]) }
        }
        val o = ordenDeFrases(); assertEquals((1..FRASES).toList(), o.sorted()); assertEquals(DE_LA_MARCA, o.chunked(FRASES / DE_LA_MARCA).count { t -> t.count { it <= DE_LA_MARCA } == 1 })
    }

    @Test fun `en la cancion de la voz no hay adelanto`() {
        app.getSharedPreferences("locucion", 0).edit().clear().commit(); Mesa.asomado = null
        Mesa.poner(app, Sonido(adelanto = 10, locucion = 2))
        val player = ExoPlayer.Builder(app).build(); val b = Barajador(player, emptyMap()); val pedidos = java.util.Collections.synchronizedList(ArrayList<String>())
        val t = Tecnico(app, player, b, Memoria(app, null), { _, _ -> null }, { _, _, _ -> null }, leerAdelanto = { x, y, _ -> pedidos += "${x.mediaId}>${y.mediaId}"; Adelanto(Pcm(ShortArray(9), HZ, 1), 1, false, 1f) },
            leerFrase = { x, n -> pedidos += "${x.mediaId} voz $n"; Adelanto(Pcm(ShortArray(9), HZ, 1), 1, false, 1f, true) })
        player.addListener(t)
        fun quieto() { Thread.sleep(80); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(40); shadowOf(Looper.getMainLooper()).idle() }
        player.setMediaItems((1L..4L).map { cancion(it, "C$it", dur = 200_000).aItem() }); quieto()
        assertEquals(listOf("1 voz 1"), pedidos.toList()); assertTrue(Mesa.adelanto!!.voz)
        player.seekToNextMediaItem(); quieto(); assertEquals("si no alcanzó a hablar, pasa a la otra", "2 voz 1", pedidos.last())
        Mesa.asomado = Mesa.adelanto
        player.seekToNextMediaItem(); quieto(); assertEquals("3>4", pedidos.last()); assertFalse(Mesa.adelanto!!.voz); assertNull(Mesa.asomado)
        t.cerrar(); player.release()
    }

    @Test fun `la frase se pone al nivel de la cancion`() {
        fun pcm(v: Int) = Pcm(ShortArray(HZ) { (if (it % 2 == 0) v else -v).toShort() }, HZ, 1)
        val f = armarFrase(pcm(4000), pcm(6000), 61.5); assertEquals(1.5f, f.fuerza, .01f); assertEquals(61_500_000L, f.enUs); assertTrue(f.voz)
        assertEquals(2.2f, armarFrase(pcm(1000), pcm(9000), 1.0).fuerza); assertEquals(.5f, armarFrase(pcm(9000), pcm(0), 1.0).fuerza)
    }
}
