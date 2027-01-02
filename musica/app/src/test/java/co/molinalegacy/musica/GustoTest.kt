package co.molinalegacy.musica

import android.app.Application
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class GustoTest {
    @Test fun `va y vuelve sin perder nada`() {
        val g = Gusto(Fondo.FOTO, "fondo-7.jpg", .5f, .25f, 0xFF1DB96A.toInt(), 1.15f, false, true).mover(Pieza.LISTAS, -1).alternar(Pieza.GENEROS).copy(pintura = false)
        assertEquals(g, Gusto.deTexto(g.aTexto()))
        assertEquals(listOf(Pieza.PARA_USTED, Pieza.LISTAS, Pieza.CUADRICULA), g.de(Grupo.INICIO))
        assertEquals(g, g.mover(Pieza.PARA_USTED, -1))
    }

    @Test fun `lo raro queda como de fabrica`() {
        assertEquals(Gusto(), Gusto.deTexto(null)); assertEquals(Gusto(), Gusto.deTexto("hola")); assertEquals(Gusto(), Gusto.deTexto("""{"fondo":"OTRO","orden":["X"]}"""))
        assertEquals(Pieza.entries.toSet(), Gusto.deTexto("""{"orden":["MAS"]}""").orden.toSet())
        assertEquals("el violeta de antes pasa al nuevo", Gusto(), Gusto.deTexto(Gusto(color = 0xFF7A2BFF.toInt()).aTexto()))
        assertEquals("a.jpg", Gusto.deTexto("""{"foto":"../../a.jpg"}""").foto)
    }

    @Test fun `con cualquier color se lee`() {
        assertEquals(VIOLETA, legible(VIOLETA, 2.6))
        for (h in 0 until 360 step 5) for (s in listOf(0f, .5f, 1f)) for (v in listOf(0f, .5f, 1f)) {
            val c = android.graphics.Color.HSVToColor(floatArrayOf(h.toFloat(), s, v))
            val f = legible(c, 2.6); val claro = legible(c, 6.0)
            assertTrue(contraste(claro, 0xFF25232C.toInt()) >= 6); assertTrue("$h $s $v", contraste(f, encima(f)) >= 4.5)
        }
        for (b in 1..100) { val v = (b / 100f * (1 - veloMinimo(b / 100f)) * 255).toInt(); assertTrue(contraste(0xFF92929B.toInt(), (0xFF shl 24) or (v * 0x10101)) >= 4.5) }
    }

    @Test fun `la copia lleva el diseno y las viejas siguen sirviendo`() {
        val c = Copia(emptyList(), listOf("a"), emptyList(), emptyList(), Gusto().alternar(Pieza.MAS).aTexto(), "Zm90bw==")
        assertEquals(c, Copia.deTexto(c.aTexto()))
        assertNull(Copia.deTexto(Copia(emptyList(), emptyList(), emptyList(), emptyList()).aTexto()).gusto)
    }

    private val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Application>()).build()
    private val avisos = mutableListOf<Long>()
    private val d = Dormilon(player) { avisos += it }
    private fun pasa(min: Long, seg: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(min * 60 + seg))
    private fun suena() { player.addListener(d); player.setMediaItem(MediaItem.fromUri("x")); player.playWhenReady = true }

    @Test fun `baja el volumen y pausa a la hora pedida`() {
        suena(); d.poner(10, false)
        pasa(9); assertTrue(player.playWhenReady); assertEquals(1f, player.volume)
        pasa(1, 2); assertTrue(player.volume < 1f); assertTrue(player.playWhenReady)
        pasa(0, 10); assertFalse(player.playWhenReady); assertEquals(1f, player.volume); assertEquals(0L, avisos.last())
    }

    @Test fun `deja terminar la cancion`() {
        suena(); d.poner(10, true); pasa(11)
        assertTrue(player.playWhenReady); assertTrue(player.pauseAtEndOfMediaItems); assertEquals(AL_ACABAR, avisos.last())
        d.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertFalse(player.pauseAtEndOfMediaItems); assertEquals(0L, avisos.last())
    }

    @Test fun `quitarlo de verdad lo quita`() {
        suena(); d.poner(5, true); d.poner(0, false); pasa(10)
        assertTrue(player.playWhenReady); assertFalse(player.pauseAtEndOfMediaItems); assertEquals(0L, avisos.last())
    }
}
