package co.molinalegacy.musica

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class RecomendadorTest {
    private val zona = ZoneId.of("America/Bogota")
    private fun t(dia: Int, hora: Int, min: Int = 0) = LocalDateTime.of(2027, 1, 4, hora, min).plusDays(dia.toLong()).atZone(zona).toInstant().toEpochMilli() // día 0 es lunes
    private fun oir(c: Cancion, cuando: Long, fin: Fin = Fin.COMPLETA, anterior: Cancion? = null) = Escucha(cuando, c.clave, if (fin == Fin.SALTO) 5_000 else 200_000, 200_000, fin, anterior?.clave)
    private val musica = (1L..60L).map { cancion(it, "Canción $it", "Artista ${it % 12}") }
    private fun rec(e: List<Escucha>, ahora: Long, fav: List<String> = emptyList(), no: List<String> = emptyList()) = Recomendador(musica, e, fav, no, ahora, zona)

    /** Entre semana oye 1 a 10 en la mañana y 11 a 20 en la noche; las demás, casi nunca. */
    @Test fun `aprende las costumbres de una persona mejor que poner las mas oidas`() {
        val r = Random(7)
        val e = ArrayList<Escucha>()
        for (d in 0 until 28) {
            fun tanda(hora: Int, grupo: List<Cancion>) = repeat(6) { n -> e += oir(if (r.nextInt(6) == 0) musica.random(r) else grupo.random(r), t(d, hora, n * 4)) }
            tanda(7, musica.subList(0, 10)); tanda(21, musica.subList(10, 20)); tanda(21, musica.subList(10, 20))
        }
        fun aciertos(hora: Int, grupo: IntRange) = (0 until 20).map { s -> rec(e, t(28, hora)).mezcla(10, azar = Random(s)).count { it.cancion.id.toInt() in grupo } }.average()
        val manana = aciertos(7, 1..10); val noche = aciertos(21, 11..20)
        val masOidas = e.groupingBy { it.clave }.eachCount().entries.sortedByDescending { it.value }.take(10).map { it.key }
        val fijo = masOidas.count { k -> musica.first { it.clave == k }.id in 1..10 }
        println("ACIERTOS de 10: mañana=$manana noche=$noche; las más oídas en la mañana=$fijo; al azar=1.7")
        assertTrue("$manana", manana >= 4.5); assertTrue("$noche", noche >= 4.5); assertTrue(manana > fijo)
    }

    @Test fun `no sugiere vetadas ni voces, ni repite`() {
        val no = musica.take(30).map { it.clave }
        val m = Recomendador(musica + cancion(99, "voz", voz = true), emptyList(), emptyList(), no, t(0, 8), zona).mezcla(30).map { it.cancion }
        assertEquals(30, m.distinct().size); assertTrue(m.none { it.clave in no || it.voz })
    }

    @Test fun `lo que acaba de sonar descansa`() {
        val e = (1..20).map { oir(musica[0], t(it, 8)) } + oir(musica[0], t(21, 7, 30))
        assertNotEquals(musica[0], rec(e, t(21, 8)).mezcla(1, azar = Random(1)).first().cancion)
        assertEquals(musica[0], rec(e, t(23, 8)).mezcla(1, azar = Random(1)).first().cancion)
    }

    @Test fun `un salto pesa poco y varios del mismo artista si pesan`() {
        val base = (0 until 10).map { oir(musica[0], t(it, 8)) }
        fun veces(e: List<Escucha>) = (0 until 60).count { s -> musica[0] in rec(e, t(12, 8)).mezcla(3, azar = Random(s)).map { it.cancion } }
        val sin = veces(base); val uno = veces(base + oir(musica[0], t(5, 9), Fin.SALTO))
        val varios = veces(base + listOf(12L, 24L, 36L).map { id -> oir(musica[id.toInt()], t(12, 7, 30) + id * 1000, Fin.SALTO) })
        assertTrue("$sin $uno", uno > sin * .8); assertTrue("$sin $varios", varios < sin)
    }

    @Test fun `aprende cuales van juntas y dice la verdad en el porque`() {
        val e = (0 until 4).flatMap { listOf(oir(musica[3], t(it, 8)), oir(musica[8], t(it, 8, 5), anterior = musica[3])) }
        val s = rec(e, t(6, 8)).mezcla(1, tras = musica[3].clave, evitar = listOf(musica[3].clave), azar = Random(2)).single()
        assertEquals(musica[8], s.cancion); assertEquals("Suele ir después de «Canción 4»", s.porque)
        val m = rec(e, t(6, 8)).paraAhora(1).single { true }
        assertTrue(m.porque, m.porque == "La pone mucho en la mañana" || m.cancion !in listOf(musica[3], musica[8]))
        assertEquals("Domingo en la mañana", rec(e, t(6, 8)).titulo())
        assertEquals(rec(e, t(6, 8)).paraAhora(), rec(e, t(6, 8)).paraAhora())
    }

    @Test fun `hace rato no la oye`() {
        val e = listOf(oir(musica[0], t(0, 8)), oir(musica[0], t(1, 8)), oir(musica[1], t(0, 8)), oir(musica[2], t(0, 9)), oir(musica[2], t(39, 9)))
        assertEquals(listOf("Canción 1" to "Hace 5 semanas no la oye"), rec(e, t(40, 8)).haceRato().map { it.cancion.titulo to it.porque })
    }

    @Test fun `funciona sin historial y con una sola cancion`() {
        assertEquals(15, rec(emptyList(), t(0, 8)).paraAhora().distinctBy { it.cancion }.size)
        assertEquals(1, Recomendador(musica.take(1), emptyList(), emptyList(), emptyList(), t(0, 8), zona).mezcla(5, evitar = listOf(musica[0].clave)).size)
        assertTrue(Recomendador(emptyList(), emptyList(), emptyList(), emptyList(), t(0, 8), zona).mezcla(5).isEmpty())
    }

    @Test fun `el aleatorio deja lo reciente para el final`() {
        val claves = musica.map { it.clave }; val ahora = t(0, 8)
        val recientes = (0 until 15).associate { claves[it] to ahora - 3_600_000L }
        val puestos = (0 until 100).flatMap { s ->
            val o = barajar(claves, musica.map { it.artista }, 30, recientes, ahora, Random(s))
            assertEquals(30, o.first()); assertEquals(claves.indices.toList(), o.sorted())
            (0 until 15).map(o::indexOf)
        }.average()
        println("PUESTO medio de lo reciente: $puestos (al azar 30)"); assertTrue("$puestos", puestos > 33)
    }

    @Test fun `la copia va y vuelve sin duplicar y rechaza otros archivos`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val a = Memoria(ctx, null)
        a.guardar(Escucha(5, "ñ\"|x", 90_000, 200_000, Fin.COMPLETA, null)); a.guardar(Escucha(6, "b", 3_000, 200_000, Fin.SALTO, "ñ\"|x"))
        a.marcarFavorita("b", true); a.vetar("c", true); a.agregar(a.crearLista("Gym"), listOf("b"))
        val b = Memoria(ctx, null).apply { agregar(crearLista("Gym"), listOf("z")); marcarFavorita("z", true) }
        repeat(2) { b.recuperar(Copia.deTexto(a.copiar().aTexto())) }
        assertEquals(a.escuchas(), b.escuchas()); assertEquals(setOf("b", "z"), b.favoritas().toSet()); assertEquals(listOf("c"), b.vetadas())
        assertEquals(listOf("z", "b"), b.listas().single().claves)
        listOf("", "hola", "{}", "{\"app\":\"otra\",\"version\":1}", a.copiar().aTexto().dropLast(20)).forEach { assertTrue(runCatching { Copia.deTexto(it) }.isFailure) }
    }

    @Test fun `actualizar desde la 1 punto 0 conserva lo aprendido`() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath("vieja.db").apply { parentFile!!.mkdirs() }, null).use { db ->
            db.execSQL("CREATE TABLE escucha(inicio INTEGER PRIMARY KEY, clave TEXT NOT NULL, escuchado INTEGER NOT NULL, duracion INTEGER NOT NULL, fin TEXT NOT NULL, anterior TEXT, cuenta INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE favorita(clave TEXT PRIMARY KEY, cuando INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE lista(id INTEGER PRIMARY KEY AUTOINCREMENT, nombre TEXT NOT NULL)")
            db.execSQL("CREATE TABLE en_lista(lista INTEGER NOT NULL REFERENCES lista(id) ON DELETE CASCADE, clave TEXT NOT NULL, puesto INTEGER PRIMARY KEY AUTOINCREMENT, UNIQUE(lista, clave))")
            db.execSQL("INSERT INTO escucha VALUES(1,'a',60000,200000,'COMPLETA',NULL,1)"); db.execSQL("INSERT INTO favorita VALUES('a',1)"); db.version = 1
        }
        val m = Memoria(ctx, "vieja.db")
        assertEquals("a", m.escuchas().single().clave); assertEquals(listOf("a"), m.favoritas()); m.vetar("a", true); assertEquals(listOf("a"), m.vetadas()); m.guardarVolumen("a", -9f); assertEquals(mapOf("a" to -9f), m.volumenes())
    }
}
