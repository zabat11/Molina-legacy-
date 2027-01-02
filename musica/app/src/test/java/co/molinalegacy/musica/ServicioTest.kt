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

        val otro = Robolectric.buildService(Servicio::class.java).create().get()
        val p2 = otro.onGetSession(androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo("x", 1, 1, 1, 1, true, android.os.Bundle()))!!.player
        assertEquals(4, p2.mediaItemCount); assertFalse(p2.playWhenReady)
    }
}
