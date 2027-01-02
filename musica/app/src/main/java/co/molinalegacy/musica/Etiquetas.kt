package co.molinalegacy.musica

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.CRC32

/** El mismo archivo abierto para leer y para escribir: Android entrega un solo permiso, pero Java pide un canal para cada cosa. */
internal class DosVias(private val lee: FileChannel, private val pone: FileChannel) {
    fun size() = lee.size()
    fun read(b: ByteBuffer, donde: Long) = lee.read(b, donde)
    fun transferTo(desde: Long, n: Long, a: FileChannel) = lee.transferTo(desde, n, a)
    fun write(b: ByteBuffer, donde: Long) = pone.write(b, donde)
    fun truncate(n: Long) { pone.truncate(n) }
    fun force(todo: Boolean) = pone.force(todo)
}

data class Nombre(val titulo: String?, val artista: String?, val album: String?)

private class Parte(val id: String, val banderas: ByteArray, val datos: ByteArray)

/** Los datos escritos dentro de un MP3 (norma ID3v2). Lo que no se cambia, como la carátula, queda igual. */
internal class Etiqueta private constructor(private val version: Int, private val partes: List<Parte>, /** Lo que ocupa hoy al comienzo del archivo. */ val ocupa: Int) {
    private val corta get() = version == 2
    private fun clave(larga: String) = if (corta) mapOf("TIT2" to "TT2", "TPE1" to "TP1", "TALB" to "TAL").getValue(larga) else larga

    fun texto(larga: String): String? = partes.firstOrNull { it.id == clave(larga) }?.datos?.let { d ->
        if (d.isEmpty()) return null
        val juego = when (d[0].toInt()) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        String(d, 1, d.size - 1, juego).trimEnd('\u0000')
    }

    fun con(n: Nombre): Etiqueta {
        val nuevos = listOf("TIT2" to n.titulo, "TPE1" to n.artista, "TALB" to n.album).mapNotNull { (k, v) -> v?.let { clave(k) to it } }
        val ids = nuevos.map { it.first }.toSet()
        return Etiqueta(version, nuevos.map { (k, v) -> Parte(k, ByteArray(2), byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + v.toByteArray(Charsets.UTF_16LE)) } + partes.filter { it.id !in ids }, ocupa)
    }

    /** Si cabe donde estaba, ocupa lo mismo y la música ni se mueve. */
    fun aBytes(): ByteArray {
        val cabeza = if (corta) 6 else 10
        val cuerpo = partes.sumOf { cabeza + it.datos.size }
        val total = if (10 + cuerpo <= ocupa) ocupa else 10 + cuerpo + 2048
        val b = ByteBuffer.allocate(total)
        b.put("ID3".toByteArray()).put(version.toByte()).put(0).put(0).put(repartido(total - 10))
        for (p in partes) {
            b.put(p.id.toByteArray(Charsets.ISO_8859_1))
            val n = p.datos.size
            when (version) { 2 -> b.put((n shr 16).toByte()).put((n shr 8).toByte()).put(n.toByte()); 3 -> b.putInt(n).put(p.banderas); else -> b.put(repartido(n)).put(p.banderas) }
            b.put(p.datos)
        }
        return b.array()
    }

    companion object {
        private fun repartido(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
        private fun junto(b: ByteArray, i: Int) = (b[i].toInt() and 127 shl 21) or (b[i + 1].toInt() and 127 shl 14) or (b[i + 2].toInt() and 127 shl 7) or (b[i + 3].toInt() and 127)
        private fun entero(b: ByteArray, i: Int, n: Int) = (0 until n).fold(0) { s, k -> s shl 8 or (b[i + k].toInt() and 255) }
        private fun sinRelleno(b: ByteArray): ByteArray { val o = java.io.ByteArrayOutputStream(b.size); var i = 0; while (i < b.size) { o.write(b[i].toInt()); if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++; i++ }; return o.toByteArray() }

        /** Null si no es un MP3 o trae algo que no sé conservar: mejor no tocarlo. */
        fun leer(c: DosVias): Etiqueta? {
            val h = ByteArray(10)
            if (c.read(ByteBuffer.wrap(h), 0) < 10) return null
            if (String(h, 0, 3, Charsets.ISO_8859_1) != "ID3") return if (h[0] == 0xFF.toByte() && h[1].toInt() and 0xE0 == 0xE0) Etiqueta(3, emptyList(), 0) else null
            val v = h[3].toInt(); val marcas = h[5].toInt()
            if (v !in 2..4 || marcas and 0x10 != 0 || v == 2 && marcas and 0x40 != 0) return null
            val largo = junto(h, 6)
            if (largo + 10L > c.size()) return null
            var b = ByteArray(largo)
            val bb = ByteBuffer.wrap(b)
            while (bb.hasRemaining()) if (c.read(bb, 10L + bb.position()) < 0) return null
            if (marcas and 0x80 != 0 && v < 4) b = sinRelleno(b)
            val desde = if (marcas and 0x40 == 0) 0 else if (v == 3) 4 + entero(b, 0, 4) else junto(b, 0)
            val partes = partes(b, desde, v, true) ?: (if (v == 4) partes(b, desde, v, false) else null) ?: return null
            return Etiqueta(v, partes, largo + 10)
        }

        /** [norma]: algunos programas escriben mal los tamaños de la versión 4. */
        private fun partes(b: ByteArray, desde: Int, v: Int, norma: Boolean): List<Parte>? {
            val nId = if (v == 2) 3 else 4; val cabeza = if (v == 2) 6 else 10
            val l = ArrayList<Parte>()
            var i = desde
            while (i + cabeza <= b.size && b[i] != 0.toByte()) {
                val id = String(b, i, nId, Charsets.ISO_8859_1)
                if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) return null
                val n = if (v == 2) entero(b, i + 3, 3) else if (v == 4 && norma) junto(b, i + 4) else entero(b, i + 4, 4)
                if (n < 0 || n > b.size - i - cabeza) return null
                var datos = b.copyOfRange(i + cabeza, i + cabeza + n)
                var banderas = if (v == 2) ByteArray(2) else b.copyOfRange(i + 8, i + 10)
                if (v == 4 && banderas[1].toInt() and 3 != 0) { // relleno y tamaño por parte: se guardan ya limpios
                    if (banderas[1].toInt() and 1 != 0) { if (n < 4) return null; datos = datos.copyOfRange(4, n) }
                    if (banderas[1].toInt() and 2 != 0) datos = sinRelleno(datos)
                    if (banderas[1].toInt() and 0x0C != 0) return null
                    banderas = byteArrayOf(banderas[0], (banderas[1].toInt() and 0x40).toByte())
                }
                l += Parte(id, banderas, datos)
                i += cabeza + n
            }
            return l
        }
    }
}

private fun suma(c: DosVias, desde: Long): Long {
    val crc = CRC32(); val b = ByteBuffer.allocate(1 shl 16); var p = desde
    while (true) { b.clear(); val n = c.read(b, p); if (n <= 0) break; crc.update(b.array(), 0, n); p += n }
    return crc.value
}

private fun poner(c: DosVias, b: ByteBuffer, donde: Long) { var p = donde; while (b.hasRemaining()) p += c.write(b, p) }

/**
 * Escribe los nombres en el MP3 abierto en [c]. Guarda antes una copia completa en [respaldo] y comprueba al final
 * que la música quedó igual; si algo sale mal, devuelve el archivo como estaba.
 */
internal fun escribirNombre(c: DosVias, n: Nombre, respaldo: File): Boolean {
    val vieja = Etiqueta.leer(c) ?: return false
    val nueva = vieja.con(n).aBytes()
    val largo = c.size()
    val musica = suma(c, vieja.ocupa.toLong())
    // Solo se llama respaldo cuando está completo: una copia a medias no sirve para devolver nada.
    val tmp = File(respaldo.path + ".tmp")
    RandomAccessFile(tmp, "rw").use { r -> r.setLength(0); var p = 0L; while (p < largo) { val k = c.transferTo(p, largo - p, r.channel.position(p)); if (k <= 0) return false; p += k }; r.fd.sync() }
    if (!tmp.renameTo(respaldo)) return false
    val bien = runCatching {
        if (nueva.size != vieja.ocupa) RandomAccessFile(respaldo, "r").use { r ->
            val b = ByteBuffer.allocate(1 shl 16); var p = vieja.ocupa.toLong(); var q = nueva.size.toLong()
            while (true) { b.clear(); val k = r.channel.read(b, p); if (k <= 0) break; b.flip(); poner(c, b, q); p += k; q += k }
        }
        poner(c, ByteBuffer.wrap(nueva), 0)
        c.force(true)
        val leida = Etiqueta.leer(c)!!
        c.size() == largo - vieja.ocupa + nueva.size && suma(c, nueva.size.toLong()) == musica &&
            listOf("TIT2" to n.titulo, "TPE1" to n.artista, "TALB" to n.album).all { (k, v) -> v == null || leida.texto(k) == v }
    }.getOrDefault(false)
    if (!bien) devolver(c, respaldo)
    respaldo.delete()
    return bien
}

/** Si esto falla (memoria llena, por ejemplo) lanza el error y el respaldo no se borra. */
internal fun devolver(c: DosVias, respaldo: File) {
    RandomAccessFile(respaldo, "r").use { r -> val b = ByteBuffer.allocate(1 shl 16); var p = 0L; while (true) { b.clear(); val k = r.channel.read(b, p); if (k <= 0) break; b.flip(); poner(c, b, p); p += k } }
    c.truncate(respaldo.length()); c.force(true)
}

// --- Canciones repetidas ---

/** La misma canción varias veces: igual título, duración casi igual, y el mismo artista o uno sin nombre. La primera de cada grupo es la mejor. */
fun repetidas(canciones: List<Cancion>): List<List<Cancion>> = canciones.groupBy { sinTildes(it.titulo) }.values.filter { it.size > 1 }.flatMap { iguales ->
    val grupos = ArrayList<MutableList<Cancion>>()
    for (c in iguales.sortedWith(compareBy({ it.artista == ARTISTA_DESCONOCIDO }, { it.duracion }))) {
        val g = grupos.firstOrNull { g -> kotlin.math.abs(g[0].duracion - c.duracion) <= 2000 && (c.artista == ARTISTA_DESCONOCIDO || sinTildes(g[0].artista) == sinTildes(c.artista)) }
        if (g != null) g += c else grupos += mutableListOf(c)
    }
    grupos.filter { it.size > 1 }.map { g -> g.sortedWith(compareByDescending<Cancion> { it.calidad / 16 }.thenBy { it.artista == ARTISTA_DESCONOCIDO }.thenBy { it.agregada }) }
}
