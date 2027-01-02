package co.molinalegacy.musica

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
class OrdenTest {
    private val musica = ByteArray(70_000) { if (it == 0) -1 else if (it == 1) 0xFB.toByte() else (it * 31 % 251).toByte() }
    private val foto = ByteArray(3000) { (it % 256).toByte() }
    private fun partido(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
    private fun normal(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    private fun archivo(b: ByteArray) = File.createTempFile("cancion", ".mp3").apply { writeBytes(b); deleteOnExit() }
    private fun etiqueta(v: Int, sobra: Int, tam: (Int) -> ByteArray): ByteArray {
        fun p(id: String, d: ByteArray) = if (v == 2) id.toByteArray() + normal(d.size).drop(1) + d else id.toByteArray() + tam(d.size) + ByteArray(2) + d
        val l = v == 2
        val c = p(if (l) "TT2" else "TIT2", byteArrayOf(0) + "Viejo (Video Oficial)".toByteArray()) + p(if (l) "PIC" else "APIC", foto) + p(if (l) "TCO" else "TCON", byteArrayOf(0) + "Salsa".toByteArray()) + ByteArray(sobra)
        return "ID3".toByteArray() + byteArrayOf(v.toByte(), 0, 0) + partido(c.size) + c
    }
    private fun <T> abrir(f: File, que: (DosVias) -> T) = RandomAccessFile(f, "rw").use { que(DosVias(it.channel, it.channel)) }
    private fun contiene(a: ByteArray, b: ByteArray) = String(a, Charsets.ISO_8859_1).contains(String(b, Charsets.ISO_8859_1))

    @Test fun `escribe el nombre y no toca ni la musica ni la caratula`() {
        val n = Nombre("Corazón ñandú 🎵", "José José", null)
        val casos = mapOf("v3 con espacio" to etiqueta(3, 500, ::normal), "v3 justa" to etiqueta(3, 0, ::normal), "v4" to etiqueta(4, 0, ::partido), "v4 mal escrita" to etiqueta(4, 300, ::normal), "v2" to etiqueta(2, 0, ::normal), "sin nada" to ByteArray(0))
        for ((caso, e) in casos) {
            val f = archivo(e + musica); val r = File.createTempFile("resp", null)
            assertTrue(caso, abrir(f) { escribirNombre(it, n, r) }); assertFalse(caso, r.exists())
            abrir(f) { val x = Etiqueta.leer(it)!!; assertEquals(caso, n.titulo, x.texto("TIT2")); assertEquals(caso, n.artista, x.texto("TPE1")) }
            val b = f.readBytes()
            assertArrayEquals(caso, musica, b.copyOfRange(b.size - musica.size, b.size))
            if (e.isNotEmpty()) assertTrue(caso, contiene(b, foto))
            if (caso == "v3 con espacio") assertEquals("no crece", e.size + musica.size, b.size)
            // Una segunda vez ya cabe: el archivo no sigue creciendo.
            assertTrue(abrir(f) { escribirNombre(it, Nombre("Otro", null, "Disco"), r) }); assertEquals(caso, b.size.toLong(), f.length())
        }
    }

    @Test fun `lo que no entiende no lo toca`() {
        for (b in listOf("RIFF....WAVE".toByteArray() + musica, "ID3".toByteArray() + byteArrayOf(3, 0, 0) + partido(9_000_000) + musica, "ID3".toByteArray() + byteArrayOf(3, 0, 0) + partido(40) + "basura!!".toByteArray() + musica)) {
            val f = archivo(b); val r = File.createTempFile("resp", null)
            assertFalse(abrir(f) { escribirNombre(it, Nombre("x", null, null), r) }); assertArrayEquals(b, f.readBytes())
        }
    }

    @Test fun `si falla a la mitad deja el archivo como estaba`() {
        val b = etiqueta(3, 0, ::normal) + musica; val f = archivo(b); val r = File.createTempFile("resp", null)
        // Un disco que daña lo primero que se escribe.
        val malo = RandomAccessFile(f, "rw"); var veces = 0
        val canal = object : java.nio.channels.FileChannel() {
            val c = malo.channel
            override fun write(s: java.nio.ByteBuffer, p: Long): Int { if (++veces == 2) throw java.io.IOException("lleno"); return c.write(s, p) }
            override fun truncate(n: Long) = apply { c.truncate(n) }
            override fun force(m: Boolean) = c.force(m)
            override fun read(d: java.nio.ByteBuffer) = c.read(d); override fun read(d: java.nio.ByteBuffer, p: Long) = c.read(d, p); override fun read(d: Array<java.nio.ByteBuffer>, o: Int, n: Int) = c.read(d, o, n)
            override fun write(s: java.nio.ByteBuffer) = c.write(s); override fun write(s: Array<java.nio.ByteBuffer>, o: Int, n: Int) = c.write(s, o, n)
            override fun position() = c.position(); override fun position(n: Long) = apply { c.position(n) }; override fun size() = c.size()
            override fun transferTo(p: Long, n: Long, t: java.nio.channels.WritableByteChannel) = c.transferTo(p, n, t); override fun transferFrom(s: java.nio.channels.ReadableByteChannel, p: Long, n: Long) = c.transferFrom(s, p, n)
            override fun map(m: MapMode, p: Long, n: Long) = c.map(m, p, n); override fun lock(p: Long, n: Long, s: Boolean) = c.lock(p, n, s); override fun tryLock(p: Long, n: Long, s: Boolean) = c.tryLock(p, n, s)
            override fun implCloseChannel() = c.close()
        }
        assertFalse(escribirNombre(DosVias(malo.channel, canal), Nombre("Nuevo nombre bastante largo para que no quepa", null, null), r)); malo.close()
        assertArrayEquals(b, f.readBytes())
    }

    @Test fun `encuentra las repetidas y escoge la mejor`() {
        fun c(id: Long, t: String, a: String, d: Long, kbps: Int) = cancion(id, t, a, d).copy(bytes = d * kbps / 8)
        val g = repetidas(listOf(c(1, "Café", "Nach", 200_000, 128), c(2, "cafe", "NACH", 201_000, 320), c(3, "Café", ARTISTA_DESCONOCIDO, 200_500, 320), c(4, "Café", "Otro", 200_000, 320), c(5, "Café", "Nach", 260_000, 320), c(6, "Sola", "Nach", 1, 1)))
        assertEquals(listOf(listOf(2L, 3L, 1L)), g.map { l -> l.map { it.id } })
    }

    @Test fun `lo aprendido pasa al nombre nuevo`() {
        val m = Memoria(androidx.test.core.app.ApplicationProvider.getApplicationContext(), null)
        m.guardar(Escucha(1, "vieja", 90_000, 200_000, Fin.COMPLETA, null)); m.guardar(Escucha(2, "nueva", 90_000, 200_000, Fin.COMPLETA, "vieja"))
        m.marcarFavorita("vieja", true); m.marcarFavorita("nueva", true); val l = m.crearLista("Gym"); m.agregar(l, listOf("vieja", "b")); m.guardarVolumen("vieja", -9f)
        m.renombrar(listOf("vieja" to "nueva", "b" to "b"))
        assertEquals(listOf("nueva" to 2), m.resumen().masEscuchadas); assertEquals("nueva", m.escuchas()[1].anterior); assertEquals(listOf("nueva"), m.favoritas())
        assertEquals(listOf("nueva", "b"), m.listas().single().claves); assertEquals(mapOf("nueva" to -9f), m.volumenes())
    }

    @Test fun `una carpeta oculta no sale pero lo que suena se sigue viendo`() {
        val a = cancion(1, "A"); val b = cancion(2, "B").copy(carpeta = "WhatsApp")
        val c = Coleccion(listOf(a, b), setOf("WhatsApp"))
        assertEquals(listOf(a), c.musica); assertEquals(1, c.carpetas.size); assertEquals(2, c.todasLasCarpetas.size); assertEquals(b, c.id("2")); assertNull(c.clave(b.clave))
    }
}
