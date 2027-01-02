package co.molinalegacy.musica

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

data class Sugerencia(val cancion: Cancion, val porque: String)

private const val HORA = 3_600_000.0
const val DIA = 86_400_000L

/**
 * Aprende los gustos de una sola persona a partir de sus escuchas, sin comparar con nadie.
 *
 * El gusto se mide como la memoria humana (modelo ACT-R, usado en estudios de repetición musical): cada escucha deja
 * una huella que se va borrando, y muchas huellas pesan más que una. A eso se suman la hora y el día, qué suele sonar
 * después de qué, los corazones y los saltos. Lo que acaba de sonar descansa unas horas.
 */
class Recomendador(
    canciones: List<Cancion>,
    escuchas: List<Escucha>,
    favoritas: Collection<String>,
    vetadas: Collection<String>,
    private val ahora: Long,
    zona: ZoneId = ZoneId.systemDefault(),
) {
    private class Huella {
        var veces = 0
        var fuerza = 0.0
        var aEstaHora = 0.0
        var enFranja = 0
        var ultima = 0L
        var saltos = 0.0
        var cansancio = 0.0
        val antes = HashMap<String, Int>()
    }

    private val candidatas = canciones.filter { !it.voz && it.clave !in vetadas }.distinctBy { it.clave }
    private val titulos = canciones.associate { it.clave to it.titulo }
    private val artistas = canciones.associate { it.clave to it.artista }
    private val corazones = favoritas.toHashSet()
    private val huellas = HashMap<String, Huella>()
    private val porArtista = HashMap<String, Int>()
    private val artistaSaltado = HashMap<String, Int>()
    private val aEstaHoraSiempre: Double
    private val momento = Instant.ofEpochMilli(ahora).atZone(zona).toLocalDateTime()

    /** Cuántas escuchas de verdad conoce. Con pocas, sugiere más a ciegas. */
    val escuchadas: Int

    init {
        var suma = 0.0
        var n = 0
        for (e in escuchas) {
            val h = huellas.getOrPut(e.clave) { Huella() }
            val horas = ((ahora - e.inicio) / HORA).coerceAtLeast(0.0)
            val artista = artistas[e.clave]
            if (e.cuenta) {
                val cuando = Instant.ofEpochMilli(e.inicio).atZone(zona).toLocalDateTime()
                val parecido = parecido(cuando)
                val parte = if (e.fin == Fin.COMPLETA || e.duracion <= 0) 1.0 else (e.escuchado.toDouble() / e.duracion).coerceIn(0.0, 1.0)
                h.veces++
                h.fuerza += parte * (horas + 1).pow(-0.5)
                h.aEstaHora += parecido
                if (franja(cuando) == franja(momento)) h.enFranja++
                h.ultima = maxOf(h.ultima, e.inicio)
                h.cansancio += exp(-horas / 5)
                e.anterior?.let { h.antes.merge(it, 1, Int::plus) }
                if (artista != null && artista != ARTISTA_DESCONOCIDO) porArtista.merge(artista, 1, Int::plus)
                suma += parecido; n++
            } else if (e.fin == Fin.SALTO) {
                // Un salto suelto dice poco: a veces solo es que no era el momento. Se olvida en semanas.
                h.saltos += 0.5.pow(horas / 24 / 30)
                if (horas < .75 && artista != null && artista != ARTISTA_DESCONOCIDO) artistaSaltado.merge(artista, 1, Int::plus)
            }
        }
        escuchadas = n
        aEstaHoraSiempre = if (n == 0) 1.0 else (suma / n).coerceAtLeast(.05)
    }

    private fun parecido(t: LocalDateTime): Double {
        val a = t.hour + t.minute / 60.0
        val b = momento.hour + momento.minute / 60.0
        val lejos = abs(a - b).let { minOf(it, 24 - it) }
        return exp(-lejos * lejos / 8) * if (finDeSemana(t) == finDeSemana(momento)) 1.0 else .5
    }

    private fun puntaje(c: Cancion, tras: String?): Double {
        val h = huellas[c.clave]
        var p = if (c.clave in corazones) 1.0 else 0.0
        p -= .8 * minOf(artistaSaltado[c.artista] ?: 0, 3)
        if (h == null) return p
        p += .6 * ln(1 + 100 * h.fuerza)
        p += ln((h.aEstaHora + 2 * aEstaHoraSiempre) / (h.veces + 2) / aEstaHoraSiempre)
        if (tras != null) p += 1.5 * ln(1.0 + (h.antes[tras] ?: 0))
        return p - minOf(.5 * h.saltos, 2.5) - 3 * h.cansancio
    }

    private fun olvidada(c: Cancion) = (huellas[c.clave]?.ultima ?: 0L) < ahora - 21 * DIA

    private fun puntajeExplorar(c: Cancion): Double {
        val h = huellas[c.clave]
        var p = .7 * ln(1.0 + (porArtista[c.artista] ?: 0)) - .8 * minOf(artistaSaltado[c.artista] ?: 0, 3)
        if (c.clave in corazones) p += 1
        if (recien(c)) p += 1
        if (h != null) p += .4 * ln(1.0 + h.veces) - h.saltos.coerceAtMost(3.0) - 3 * h.cansancio
        return p
    }

    private fun recien(c: Cancion) = c.agregada * 1000 > ahora - 14 * DIA

    /**
     * Arma [cuantas] canciones seguidas. Una de cada cinco sale de lo olvidado o poco oído, para no encerrarse en lo mismo.
     * [evitar] son las que ya están en la cola; si la música no alcanza, vuelven a entrar las más viejas.
     */
    fun mezcla(cuantas: Int, tras: String? = null, evitar: List<String> = emptyList(), azar: Random = Random.Default): List<Sugerencia> {
        if (candidatas.isEmpty()) return emptyList()
        val usadas = ArrayDeque(evitar.takeLast(candidatas.size / 2))
        val salida = ArrayList<Sugerencia>()
        var previa = tras
        val ultimosArtistas = ArrayDeque(evitar.takeLast(2).mapNotNull { artistas[it] })
        while (salida.size < cuantas) {
            val fuera = usadas.toHashSet()
            val libres = candidatas.filter { it.clave !in fuera }
            if (libres.isEmpty()) break
            val explorar = salida.size % 5 == 3
            val grupo = if (explorar) libres.filter(::olvidada).ifEmpty { libres } else libres
            val c = grupo.maxBy {
                val repite = it.artista != ARTISTA_DESCONOCIDO && it.artista in ultimosArtistas
                (if (explorar) puntajeExplorar(it) + suerte(azar) else puntaje(it, previa) + .6 * suerte(azar)) - if (repite) 1.5 else 0.0
            }
            salida += Sugerencia(c, porque(c, previa))
            usadas += c.clave
            previa = c.clave
            ultimosArtistas += c.artista
            if (ultimosArtistas.size > 2) ultimosArtistas.removeFirst()
        }
        return salida
    }

    /** Sugerencias para este momento. No cambian a cada rato: el azar es el mismo durante toda la franja del día. */
    fun paraAhora(cuantas: Int = 15): List<Sugerencia> = mezcla(cuantas, azar = Random(momento.toLocalDate().toEpochDay() * 10 + franja(momento).ordinal))

    /** Las que le gustaban y dejó de poner hace dos semanas o más. */
    fun haceRato(): List<Sugerencia> = candidatas
        .mapNotNull { c -> huellas[c.clave]?.let { c to it } }
        .filter { (c, h) -> (h.veces >= 2 || (h.veces == 1 && c.clave in corazones)) && h.ultima < ahora - 14 * DIA }
        .sortedByDescending { (c, h) -> h.veces + (if (c.clave in corazones) 3 else 0) - h.saltos }
        .take(50).map { (c, h) -> Sugerencia(c, "Hace ${haceCuanto(h.ultima)} no la oye") }

    /** La razón que de verdad más aplica, con datos ciertos. */
    private fun porque(c: Cancion, tras: String?): String {
        val h = huellas[c.clave]
        val previa = tras?.let { titulos[it] }
        return when {
            h == null || h.veces == 0 -> when {
                c.clave in corazones -> "Le puso corazón"
                recien(c) -> "La agregó hace poco"
                (porArtista[c.artista] ?: 0) >= 3 -> "Oye bastante a ${c.artista}"
                else -> "Casi no la ha oído"
            }
            previa != null && (h.antes[tras] ?: 0) >= 2 -> "Suele ir después de «$previa»"
            h.ultima < ahora - 14 * DIA -> "Hace ${haceCuanto(h.ultima)} no la oye"
            h.enFranja >= 3 && h.enFranja * 2 >= h.veces -> "La pone mucho ${franja(momento).cuando}"
            c.clave in corazones -> "Le puso corazón"
            h.veces >= 3 -> "La ha oído ${h.veces} veces"
            else -> "La oyó hace poco"
        }
    }

    private fun haceCuanto(t: Long): String {
        val dias = (ahora - t) / DIA
        return when {
            dias < 60 -> "${dias / 7} semanas"
            dias < 365 -> "${dias / 30} meses"
            else -> "más de un año"
        }
    }

    fun titulo(): String = momento.dayOfWeek.nombre + " " + franja(momento).cuando
}

enum class Franja(val cuando: String) { MADRUGADA("en la madrugada"), MANANA("en la mañana"), TARDE("en la tarde"), NOCHE("en la noche") }

private fun franja(t: LocalDateTime) = when (t.hour) { in 0..4 -> Franja.MADRUGADA; in 5..11 -> Franja.MANANA; in 12..18 -> Franja.TARDE; else -> Franja.NOCHE }
private fun finDeSemana(t: LocalDateTime) = t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY
private val DayOfWeek.nombre get() = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")[ordinal]

/** Azar de Gumbel: sumado al puntaje, escoge más a menudo lo mejor sin escoger siempre lo mismo. */
private fun suerte(r: Random) = -ln(-ln(r.nextDouble(1e-9, 1 - 1e-9)))

/**
 * Orden aleatorio que se siente fresco: baraja varias veces y se queda con la que deja más tarde lo que sonó hace poco
 * y menos junta al mismo artista. [primera] va de primera porque ya está sonando.
 */
fun barajar(claves: List<String>, artistas: List<String>, primera: Int, ultimas: Map<String, Long>, ahora: Long, azar: Random = Random.Default): List<Int> {
    val resto = claves.indices.filter { it != primera }
    val frescura = claves.map { c -> ultimas[c]?.let { exp(-(ahora - it).coerceAtLeast(0) / HORA / 24) } ?: 0.0 }
    fun costo(o: List<Int>): Double {
        var total = 0.0
        o.forEachIndexed { p, i ->
            total += frescura[i] * (1 - p.toDouble() / o.size)
            val antes = if (p == 0) primera else o[p - 1]
            if (antes in artistas.indices && artistas[antes] == artistas[i] && artistas[i] != ARTISTA_DESCONOCIDO) total += .25 * (1 - .5 * p / o.size)
        }
        return total
    }
    val mejor = (1..16).map { resto.shuffled(azar) }.minByOrNull(::costo).orEmpty()
    return if (primera in claves.indices) listOf(primera) + mejor else mejor
}
