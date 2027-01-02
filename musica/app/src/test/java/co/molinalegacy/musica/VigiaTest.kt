package co.molinalegacy.musica

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** El reproductor de verdad tocando archivos WAV, para ver qué queda anotado. */
@RunWith(RobolectricTestRunner::class)
class VigiaTest {
    private val carpeta = File(System.getProperty("java.io.tmpdir"), "vigia${System.nanoTime()}").apply { mkdirs() }
    private val anotadas = LinkedHashMap<String, Escucha>()
    private val reloj = androidx.media3.test.utils.FakeClock(true)
    private val player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).setClock(reloj).build()

    init { player.addListener(Vigia(player, Contador({ reloj.currentTimeMillis() + 1_000_000 }) { anotadas[it.clave] = it })) }

    @After fun fin() { player.release(); carpeta.deleteRecursively() }

    private fun wav(nombre: String, seg: Int): MediaItem {
        val datos = 8000 * 2 * seg
        val b = ByteBuffer.allocate(44 + datos).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + datos).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(datos)
        val f = File(carpeta, "$nombre.wav").apply { writeBytes(b.array()) }
        return cancion(nombre.hashCode().toLong(), nombre, dur = seg * 1000L).copy(uri = Uri.fromFile(f)).aItem()
    }

    @Test fun `completa una, salta otra y termina la ultima`() {
        val items = listOf(wav("a", 10), wav("b", 60), wav("c", 8))
        player.setMediaItems(items); player.prepare()
        TestPlayerRunHelper.playUntilPosition(player, 1, 4_000)
        player.seekToNextMediaItem(); player.play()
        TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_ENDED)
        val (a, b, c) = items.map { anotadas.getValue(it.clave) }
        assertEquals(Fin.COMPLETA, a.fin); assertEquals(10_000.0, a.escuchado.toDouble(), 500.0); assertTrue(a.cuenta)
        assertEquals(Fin.SALTO, b.fin); assertEquals(4_000.0, b.escuchado.toDouble(), 500.0); assertFalse(b.cuenta)
        assertEquals(Fin.COMPLETA, c.fin); assertEquals(items[1].clave, c.anterior)
    }

    @Test fun `en aleatorio respeta la que se pide de siguiente`() {
        player.addListener(Barajador(player, emptyMap()))
        val items = (1..12).map { wav("s$it", 5) }
        player.setMediaItems(items); player.shuffleModeEnabled = true; player.prepare()
        TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_READY)
        fun orden(): List<String> = buildList { var i = player.currentTimeline.getFirstWindowIndex(true); while (i >= 0) { add(player.getMediaItemAt(i).clave); i = player.currentTimeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true) } }
        val antes = orden(); assertEquals(12, antes.distinct().size); assertEquals(items[0].clave, antes.first())
        val x = wav("x", 5); val z = wav("z", 5)
        player.addMediaItem(1, x); player.addMediaItem(z); TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player)
        assertEquals(listOf(antes[0], x.clave) + antes.drop(1) + z.clave, orden())
        player.removeMediaItem(1); TestPlayerRunHelper.runUntilPendingCommandsAreFullyHandled(player)
        assertEquals(antes + z.clave, orden())
    }

    @Test fun `un archivo borrado no detiene la musica`() {
        val items = listOf(wav("a", 5), cancion(9, "perdida").copy(uri = Uri.fromFile(File(carpeta, "no.wav"))).aItem(), wav("c", 5))
        player.setMediaItems(items); player.prepare(); player.play()
        player.playWhenReady = true
        repeat(2) { runCatching { TestPlayerRunHelper.runUntilPlaybackState(player, Player.STATE_ENDED) } }
        assertEquals(Fin.COMPLETA, anotadas.getValue(items[2].clave).fin); assertFalse(items[1].clave in anotadas)
    }
}
