package co.molinalegacy.musica

import android.graphics.Bitmap
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class OidoTest {
    private var cabe = true
    private var posicion = 0L
    private val parlante = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, m, _ ->
        when (m.name) { "handleBuffer" -> cabe; "getCurrentPositionUs" -> posicion; else -> null }
    } as AudioSink
    private val salida = Salida(parlante)

    /** Un segundo de estéreo: tono grave la primera mitad y agudo la segunda. */
    private fun segundo(): ByteBuffer = ByteBuffer.allocateDirect(44100 * 4).order(ByteOrder.nativeOrder()).apply {
        for (i in 0 until 44100) { val s = (sin(2 * PI * (if (i < 22050) 100 else 5000) * i / 44100) * 12000).toInt().toShort(); putShort(s); putShort(s) }
        flip()
    }

    private fun mas(us: Long): Int { posicion = us; salida.getCurrentPositionUs(false); val b = FloatArray(BANDAS); Oido.bandas(b, 0); assertTrue(b.all { it in 0f..1f }); return if (b.max() == 0f) -1 else b.indices.maxBy { b[it] } }

    @Test fun `dibuja lo que suena ahora y no lo que apenas va a sonar`() {
        salida.configure(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT).setChannelCount(2).setSampleRate(44100).build(), 0, null)
        Oido.mirando = true
        val inicio = 1_000_000_000_000L; val b = segundo()
        cabe = false; assertFalse(salida.handleBuffer(b, inicio, 1)); cabe = true; assertTrue(salida.handleBuffer(b, inicio, 1))
        assertEquals("no debe gastarse el sonido", 44100 * 4, b.remaining())
        assertTrue(mas(inicio + 300_000) in 0..10)
        assertTrue(mas(inicio + 900_000) in 35..44)
        Oido.mirando = false; Oido.mirando = true
        assertEquals("en silencio, quieta", -1, mas(inicio + 300_000))
        Oido.mirando = false; salida.handleBuffer(segundo(), inicio, 1)
        assertEquals("si nadie mira no trabaja", -1, mas(inicio + 300_000))
    }

    @Test fun `la onda salta con el bajo y se calma en pausa`() {
        val o = Onda()
        o.avanzar(.05f, true) { it.fill(.8f) }; assertTrue(o.golpe > .5f); assertEquals(o.en(0f), o.en(1f), .001f)
        repeat(60) { o.avanzar(.05f, false) { fail() } }; assertTrue(o.quieta)
    }

    @Test fun `el color sale de la caratula`() {
        fun b(c: Long) = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(c.toInt()) }
        assertNull(colorVivo(null)); assertNull(colorVivo(b(0xFF777777)))
        val c = colorVivo(b(0xFF2060C0))!!; assertTrue(android.graphics.Color.blue(c) > 150 && android.graphics.Color.red(c) < 60)
    }
}
