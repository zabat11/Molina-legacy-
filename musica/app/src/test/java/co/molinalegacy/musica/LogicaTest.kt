package co.molinalegacy.musica

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

fun cancion(id: Long, titulo: String, artista: String = "Artista $id", dur: Long = 200_000, album: String = "Álbum $artista", voz: Boolean = false) =
    Cancion(id, Uri.parse("content://media/external/audio/media/$id"), titulo, artista, album, dur, id, 0, "Music", "Regional", voz)

@RunWith(RobolectricTestRunner::class)
class LogicaTest {
    private var t = 1_000_000L
    private val guardadas = LinkedHashMap<Long, Escucha>()
    private val c = Contador({ t }) { guardadas[it.inicio] = it }

    private fun oir(clave: String, ms: Long, fin: Fin) { c.abrir(clave, 200_000); c.suena(); t += ms; c.cerrar(fin) }

    @Test fun `no cuenta las pausas y deja una sola fila`() {
        c.abrir("a", 200_000); c.suena(); t += 20_000; c.pausa()
        assertEquals(Fin.CORTE, guardadas.values.single().fin)
        t += 600_000; c.suena(); t += 15_000; c.cerrar(Fin.COMPLETA)
        val e = guardadas.values.single()
        assertEquals(35_000, e.escuchado); assertEquals(Fin.COMPLETA, e.fin); assertTrue(e.cuenta)
    }

    @Test fun `pasar de largo no deja rastro y saltar temprano no cuenta como escucha`() {
        oir("a", 500, Fin.SALTO); assertTrue(guardadas.isEmpty())
        oir("b", 5_000, Fin.SALTO); assertFalse(guardadas.values.single().cuenta)
    }

    @Test fun `recuerda cual sono antes solo si fue hace poco`() {
        oir("a", 60_000, Fin.COMPLETA); oir("b", 60_000, Fin.COMPLETA)
        assertEquals("a", guardadas.values.last().anterior)
        t += 3_600_000; oir("c", 60_000, Fin.COMPLETA)
        assertNull(guardadas.values.last().anterior)
    }

    @Test fun `titulos de mp3 sin etiquetas`() {
        assertEquals("Que Me Importa" to "Natanael Cano", presentar("Natanael Cano - Que Me Importa (Video Oficial)", "<unknown>", "x.mp3"))
        assertEquals("Mi canción" to ARTISTA_DESCONOCIDO, presentar(null, null, "Mi_canción.mp3"))
        assertEquals("Intro" to ARTISTA_DESCONOCIDO, presentar("01 - Intro", null, "x.mp3"))
        assertEquals("Amor (Remix)" to "Ana", presentar("Amor (Remix)", "Ana", "x.mp3"))
        assertEquals("(Official Video)" to "Ana", presentar("(Official Video)", "Ana", "x.mp3"))
    }

    @Test fun `aparta los audios de ElevenLabs`() {
        assertTrue(esVoz("ElevenLabs_audio_elevenlabs-v4_[serious] Vas d_2026-12-31", "a.mp3")); assertFalse(esVoz("Once", "once.mp3"))
        assertEquals("Vas d · 2026-12-31", presentarVoz("ElevenLabs_audio_elevenlabs-v4_[serious] Vas d_2026-12-31"))
        val col = Coleccion(listOf(cancion(1, "Zeta"), cancion(2, "Ávila"), cancion(3, "voz", voz = true)))
        assertEquals(listOf("Ávila", "Zeta"), col.musica.map { it.titulo }); assertEquals(1, col.voces.size)
    }

    @Test fun `busca sin tildes y por varias palabras`() {
        val l = listOf(cancion(1, "Corazón", "José"), cancion(2, "Corazón", "Ana"))
        assertEquals(listOf(1L), filtrar(l, "jose corazon").map { it.id })
    }

    @Test fun `la memoria guarda, cuenta y ordena`() {
        val m = Memoria(ApplicationProvider.getApplicationContext(), null)
        fun e(i: Long, k: String, ms: Long, f: Fin) = m.guardar(Escucha(i, k, ms, 200_000, f, null))
        e(1, "a", 60_000, Fin.COMPLETA); e(2, "b", 60_000, Fin.COMPLETA); e(3, "b", 10_000, Fin.CORTE); e(3, "b", 90_000, Fin.COMPLETA); e(4, "c", 4_000, Fin.SALTO)
        val r = m.resumen()
        assertEquals(listOf("b" to 2, "a" to 1), r.masEscuchadas); assertEquals(3, r.escuchas); assertEquals(1, r.saltos); assertEquals(214_000, r.tiempo); assertEquals("c", r.recientes.first())
        m.marcarFavorita("a", true); m.marcarFavorita("a", true); assertEquals(listOf("a"), m.favoritas()); m.marcarFavorita("a", false); assertTrue(m.favoritas().isEmpty())
        val l = m.crearLista(" Gym "); m.agregar(l, listOf("a")); m.agregar(l, listOf("b")); m.agregar(l, listOf("a"))
        assertEquals(Lista(l, "Gym", listOf("a", "b")), m.listas().single())
        m.quitar(l, listOf("a")); assertEquals(listOf("b"), m.listas().single().claves); m.borrarLista(l); assertTrue(m.listas().isEmpty())
    }

    @Test fun `la cola se guarda y se recupera igual`() {
        val items = listOf(cancion(1, "Uno \"raro\"", "Ñandú").aItem(), cancion(2, "voz", voz = true).aItem())
        val v = deTexto(aTexto(items))
        assertEquals(items.map { it.clave }, v.map { it.clave }); assertEquals(items[0].requestMetadata.mediaUri, v[0].localConfiguration!!.uri)
        assertEquals("Ñandú", v[0].mediaMetadata.artist.toString()); assertTrue(v[1].voz); assertEquals(200_000, v[0].duracion)
    }
}
