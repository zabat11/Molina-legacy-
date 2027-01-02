package co.molinalegacy.musica

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class CasamenteroTest {
    private val HZ = 44100

    /** Una pista sencilla: bombo, platillo y los acordes I-vi-IV-V de ese tono. El primer golpe cae en [inicio]. */
    private fun pista(bpm: Double, tono: Int, seg: Double, inicio: Double = .3, bateria: Boolean = true, soloBateria: Boolean = false): Pcm {
        val x = DoubleArray((HZ * seg).toInt()); val r = Random(7)
        val golpe = 60 / bpm
        var n = 0
        while (inicio + n * golpe < seg) {
            val d = ((inicio + n * golpe) * HZ).toInt()
            if (bateria) {
                for (i in 0 until HZ / 5) { if (d + i < x.size) { val t = i / HZ.toDouble(); x[d + i] += sin(2 * PI * 55 * t + 6 * (1 - exp(-t * 30))) * exp(-t * 18) * if (n % 4 == 0) .6 else .35 } }
                val h = d + (golpe / 2 * HZ).toInt(); for (i in 0 until HZ / 25) if (h + i < x.size) x[h + i] += r.nextGaussian() * .05 * exp(-i / (HZ * .008))
            }
            if (!soloBateria) {
                val acorde = listOf(listOf(0, 4, 7), listOf(9, 12, 16), listOf(5, 9, 12), listOf(7, 11, 14))[n / 4 % 4]
                for (nota in acorde) for (arm in 1..3) { val f = 261.6256 * 2.0.pow((tono + nota - 12) / 12.0) * arm; for (i in 0 until (golpe * HZ).toInt()) if (d + i < x.size) { val t = i / HZ.toDouble(); x[d + i] += sin(2 * PI * f * t) * .07 / arm * exp(-t * 3) * minOf(1.0, t * 200) } }
            }
            n++
        }
        return Pcm(ShortArray(x.size) { (x[it].coerceIn(-1.0, 1.0) * 30000).toInt().toShort() }, HZ, 1)
    }

    @Test fun `encuentra el ritmo y el golpe`() {
        for (bpm in listOf(76.0, 92.5, 104.0, 128.0, 140.0)) {
            val p = pulso(pista(bpm, 0, 22.0, .37))!!
            val veces = p.bpm / bpm
            assertTrue("$bpm -> ${p.bpm}", listOf(.5, 1.0, 2.0).any { abs(veces / it - 1) < .004 })
            val g = 60 / bpm; val corrido = ((p.primero - .37) % g + g) % g
            assertTrue("$bpm corrido ${minOf(corrido, g - corrido)}", minOf(corrido, g - corrido) < .02)
            assertTrue("$bpm claridad ${p.claridad}", p.claridad > CLARO)
        }
        assertNull(pulso(Pcm(ShortArray(HZ * 20), HZ, 1)))
    }

    @Test fun `encuentra el tono`() {
        for (t in 0..11) { val r = tono(pista(100.0, t, 20.0))!!; assertTrue("$t -> ${r.cual}", combinan(t, r.cual)) }
        assertTrue(combinan(0, 21)); assertTrue(combinan(0, 7)); assertFalse(combinan(0, 1)); assertFalse(combinan(0, 6)); assertEquals(12, subir(23, 1))
    }

    /** Juntas quedan a compás: el golpe de la segunda cae encima del de la primera. */
    @Test fun `si pegan quedan a compas`() {
        val a = pista(100.0, 0, 20.0, .41); val b = pista(104.0, 7, 20.0, .23)
        val x = armarAdelanto(a, 60.0, b, 12)
        assertTrue(x.juntas)
        val en = x.enUs / 1e6 - 60; val g = .6
        fun lejos(t: Double) = ((t % g) + g) % g .let { it }
        val d = lejos(en - .41); assertTrue("entra corrido $d", minOf(d, g - d) < .02)
        // Los golpes del pedazo, medidos otra vez: a 100 por minuto y desde el puro comienzo.
        val p = pulso(x.pcm, .6)!!; val c = lejos(p.primero); assertTrue("golpe corrido $c", minOf(c, g - c) < .025)
        assertEquals(12.0, x.pcm.cuadros / HZ.toDouble(), 1.3)
    }

    @Test fun `si no pegan se asoma`() {
        assertFalse(armarAdelanto(pista(100.0, 0, 20.0), 60.0, pista(120.0, 0, 20.0), 12).juntas) // otro ritmo
        assertFalse(armarAdelanto(pista(100.0, 0, 20.0), 60.0, pista(100.0, 3, 20.0), 12).juntas) // otro tono
        val s = armarAdelanto(pista(100.0, 0, 20.0), 60.0, pista(125.0, 0, 20.0), 12)
        assertEquals(12.0, s.pcm.cuadros / HZ.toDouble(), .1); assertEquals(62.0, s.enUs / 1e6, .01)
    }

    @Test fun `escoge el coro y un momento tranquilo cerca de la mitad`() {
        val f = FloatArray(400) { if (it in 200 until 250) -8f else -16f }
        assertEquals(100.0, mejorPedazo(f, 12), 3.0)
        val g = FloatArray(400) { if (it in 205 until 232) -22f else -10f }
        assertTrue("${mejorMomento(g, 12)}", mejorMomento(g, 12) in 101.0..105.0)
        assertEquals(100.0, mejorMomento(FloatArray(400) { -10f }, 12), 1.0)
    }

    /** Solo para afinar con música de verdad: no corre si no le dan una carpeta. */
    @Test fun `con musica de verdad`() {
        val dir = File(System.getenv("MUSICA_PRUEBA") ?: return)
        val l = dir.listFiles()!!.filter { it.extension == "wav" }.sorted().parallelStream().map { f ->
            val b = f.readBytes(); val s = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val p = Pcm(ShortArray(s.remaining()).also(s::get), HZ, 1); val u = pulso(p); val t = tono(p)
            "${f.name}\t${u?.bpm}\t${u?.primero}\t${u?.claridad}\t${t?.cual}\t${t?.seguro}"
        }.toList()
        File(dir.parentFile, "app.tsv").writeText(l.joinToString("\n"))
    }
}
