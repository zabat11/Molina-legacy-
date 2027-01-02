package co.molinalegacy.musica

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** La pantalla pidiéndole música al servicio verdadero. */
@RunWith(RobolectricTestRunner::class)
class ServicioTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun esperar(que: () -> Boolean) {
        val limite = System.currentTimeMillis() + 10_000
        while (!que() && System.currentTimeMillis() < limite) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        assertTrue(que())
    }

    /** La biblioteca de Android, de mentira. */
    private class Biblio(private val n: Int) : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun query(u: android.net.Uri, cols: Array<String>?, s: String?, a: Array<String>?, o: String?) = android.database.MatrixCursor(cols!!).apply {
            (1L..n).forEach { id -> addRow(cols.map { c -> when (c) { "_id" -> id; "title" -> "Tema $id"; "artist" -> if (id == 1L) "<unknown>" else "Grupo ${id % 7}"; "duration" -> 200_000L; "date_added" -> 1L; "track" -> 0; "_display_name" -> "t$id.mp3"; "relative_path" -> "Music/"; else -> null } }) }
        }
        override fun getType(u: android.net.Uri) = null
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?) = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<String>?) = 0
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<String>?) = 0
    }

    @Test fun `mi mezcla sigue sola cuando quedan pocas`() {
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("media", Biblio(80).apply { attachInfo(app, null) })
        assertEquals(80, leerBiblioteca(app).size); assertEquals(ARTISTA_DESCONOCIDO, leerBiblioteca(app).first().artista)
        val datos = 8000 * 2 * 60
        val b = java.nio.ByteBuffer.allocate(44 + datos).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + datos).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(datos)
        val f = java.io.File.createTempFile("tema", ".wav").apply { writeBytes(b.array()); deleteOnExit() }
        val control = Robolectric.buildService(Servicio::class.java).create()
        val player = control.get().onGetSession(androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo("x", 1, 1, 1, 1, true, android.os.Bundle()))!!.player
        val inicio = leerBiblioteca(app).take(3).map { it.copy(uri = android.net.Uri.fromFile(f)).aItem(mezcla = true) }
        player.setMediaItems(inicio); player.prepare(); player.play()
        esperar { player.mediaItemCount == 18 }
        val claves = (0 until 18).map { player.getMediaItemAt(it) }
        assertEquals(18, claves.map { it.clave }.distinct().size); assertTrue(claves.all { it.mezcla && it.localConfiguration != null })
        control.destroy()
    }

    @Test fun `la cola llega al servicio y vuelve al abrir de nuevo`() {
        val control = Robolectric.buildService(Servicio::class.java).create()
        val servicio = control.get()
        val cn = ComponentName(app, Servicio::class.java)
        shadowOf(app).setComponentNameAndServiceForBindService(cn, servicio.onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(cn)))
        val modelo = Modelo(app)
        val musica = (1L..3L).map { cancion(it, "Canción $it") }
        val player = servicio.onGetSession(androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo("x", 1, 1, 1, 1, true, android.os.Bundle()))!!.player
        esperar { modelo.tocar(musica, 1); player.mediaItemCount == 3 }
        assertEquals(musica[1].clave, player.currentMediaItem!!.clave)
        assertEquals(musica[1].uri, player.currentMediaItem!!.localConfiguration!!.uri)
        assertTrue(player.playWhenReady)
        esperar { modelo.cola().map { it.second } == listOf("3") }
        modelo.ponerDeSiguiente(musica[0])
        esperar { modelo.cola().map { it.second } == listOf("1", "3") }
        esperar { app.getSharedPreferences("cola", 0).getString("items", "")!!.let { it.isNotEmpty() && deTexto(it).size == 4 } }
        control.destroy()

        val otro = Robolectric.buildService(Servicio::class.java).create()
        val p2 = otro.get().onGetSession(androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo("x", 1, 1, 1, 1, true, android.os.Bundle()))!!.player
        assertEquals(4, p2.mediaItemCount); assertFalse(p2.playWhenReady)
        otro.destroy()
    }
}
