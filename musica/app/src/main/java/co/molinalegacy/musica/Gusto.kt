package co.molinalegacy.musica

import org.json.JSONArray
import org.json.JSONObject

enum class Fondo(val nombre: String) { LOBO("El lobo"), NEGRO("Negro puro"), FOTO("Una foto mía"), CARATULA("La carátula") }

enum class Grupo(val nombre: String) { INICIO("El inicio"), CUADROS("Los cuadros"), LISTAS("Las listas automáticas"), BOTONES("Los botones del reproductor") }

/** Lo que se puede mostrar, esconder y, salvo los botones, cambiar de puesto. */
enum class Pieza(val grupo: Grupo, val nombre: String) {
    PARA_USTED(Grupo.INICIO, "Para usted ahora"), CUADRICULA(Grupo.INICIO, "Los cuadros"), LISTAS(Grupo.INICIO, "Listas"),
    CANCIONES(Grupo.CUADROS, "Canciones"), ALBUMES(Grupo.CUADROS, "Álbumes"), ARTISTAS(Grupo.CUADROS, "Artistas"),
    CARPETAS(Grupo.CUADROS, "Carpetas"), GENEROS(Grupo.CUADROS, "Géneros"), MEMORIA(Grupo.CUADROS, "Mi memoria"),
    FAVORITAS(Grupo.LISTAS, "Favoritas"), HACE_RATO(Grupo.LISTAS, "Hace rato no la oye"), NUEVAS(Grupo.LISTAS, "Añadidas recientemente"),
    RECIENTES(Grupo.LISTAS, "Reproducidas recientemente"), MAS(Grupo.LISTAS, "Más reproducidas"),
    CORAZON(Grupo.BOTONES, "Favorita"), EFECTOS(Grupo.BOTONES, "Efectos de la rueda"), SALTOS(Grupo.BOTONES, "Atrás y adelante 10 segundos"), DORMIR(Grupo.BOTONES, "Temporizador"),
    ALEATORIO(Grupo.BOTONES, "Aleatorio"), REPETIR(Grupo.BOTONES, "Repetir"),
}

const val VIOLETA = 0xFF852BFF.toInt()
/** El violeta de las versiones anteriores a la 2.0: quien lo tenía pasa al nuevo. */
private const val VIOLETA_VIEJO = 0xFF7A2BFF.toInt()
val colores = listOf(
    "Violeta Molina" to VIOLETA, "Dorado" to 0xFFD4AF37.toInt(), "Azul" to 0xFF3D8BFF.toInt(), "Verde" to 0xFF1DB96A.toInt(),
    "Rojo" to 0xFFE53950.toInt(), "Naranja" to 0xFFFF7A2B.toInt(), "Rosado" to 0xFFFF4FA3.toInt(), "Plata" to 0xFFC9CCD6.toInt(),
)
val tamanos = listOf("Pequeña" to .9f, "Normal" to 1f, "Grande" to 1.15f, "Muy grande" to 1.3f)

/** La app a la manera de cada quien. */
data class Gusto(
    val fondo: Fondo = Fondo.LOBO,
    /** Nombre del archivo de la foto, dentro de la carpeta privada de la app. */
    val foto: String = "",
    val desenfoque: Float = .25f,
    val oscuro: Float = .6f,
    val color: Int = VIOLETA,
    val tamano: Float = 1f,
    val redonda: Boolean = true,
    val gira: Boolean = false,
    val efecto: Efecto = Efecto.CRISTALES,
    val orden: List<Pieza> = Pieza.entries,
    val ocultas: Set<Pieza> = setOf(Pieza.SALTOS),
    /** El fondo del reproductor: pintura líquida con las carátulas de toda la música. */
    val pintura: Boolean = true,
) {
    fun de(g: Grupo) = orden.filter { it.grupo == g }
    fun visibles(g: Grupo) = de(g).filter { it !in ocultas }
    operator fun contains(p: Pieza) = p !in ocultas

    fun alternar(p: Pieza) = copy(ocultas = if (p in ocultas) ocultas - p else ocultas + p)

    /** Sube (-1) o baja (+1) un puesto dentro de su grupo. */
    fun mover(p: Pieza, hacia: Int): Gusto {
        val otra = de(p.grupo).let { it.getOrNull(it.indexOf(p) + hacia) } ?: return this
        return copy(orden = orden.map { if (it == p) otra else if (it == otra) p else it })
    }

    fun aTexto(): String = JSONObject()
        .put("fondo", fondo.name).put("foto", foto).put("desenfoque", desenfoque.toDouble()).put("oscuro", oscuro.toDouble()).put("color", color)
        .put("tamano", tamano.toDouble()).put("redonda", redonda).put("gira", gira).put("efecto", efecto.name).put("pintura", pintura)
        .put("orden", JSONArray(orden.map { it.name })).put("ocultas", JSONArray(ocultas.map { it.name })).toString()

    companion object {
        /** Lo que falte o no se entienda queda como viene de fábrica; las piezas nuevas de otra versión aparecen al final. */
        fun deTexto(texto: String?): Gusto {
            val o = runCatching { JSONObject(texto!!) }.getOrNull() ?: return Gusto()
            val g = Gusto()
            fun piezas(n: String) = o.optJSONArray(n)?.let { a -> (0 until a.length()).mapNotNull { i -> Pieza.entries.firstOrNull { it.name == a.optString(i) } } }
            fun parte(n: String, si: Float) = o.optDouble(n, si.toDouble()).toFloat().coerceIn(0f, 1f)
            val orden = piezas("orden").orEmpty().distinct()
            return Gusto(
                Fondo.entries.firstOrNull { it.name == o.optString("fondo") } ?: g.fondo,
                o.optString("foto").substringAfterLast('/'), parte("desenfoque", g.desenfoque), parte("oscuro", g.oscuro), (o.optInt("color", g.color) or (0xFF shl 24)).let { if (it == VIOLETA_VIEJO) VIOLETA else it },
                o.optDouble("tamano", 1.0).toFloat().coerceIn(.8f, 1.4f), o.optBoolean("redonda", g.redonda), o.optBoolean("gira", g.gira),
                Efecto.entries.firstOrNull { it.name == o.optString("efecto") } ?: g.efecto,
                orden + (Pieza.entries - orden.toSet()), piezas("ocultas")?.toSet() ?: g.ocultas, o.optBoolean("pintura", g.pintura),
            )
        }
    }
}

// --- Que siempre se lea ---

private fun canal(c: Int, corre: Int) = (c shr corre and 255) / 255.0
private fun lineal(v: Double) = if (v <= .04045) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
fun luz(c: Int) = .2126 * lineal(canal(c, 16)) + .7152 * lineal(canal(c, 8)) + .0722 * lineal(canal(c, 0))

/** De 1 (no se distingue) a 21 (negro sobre blanco). Para leer cómodo se piden 4,5. */
fun contraste(a: Int, b: Int): Double = (luz(a) to luz(b)).let { (x, y) -> (maxOf(x, y) + .05) / (minOf(x, y) + .05) }

private fun aclarar(c: Int, parte: Double): Int =
    listOf(16, 8, 0).fold(0xFF shl 24) { r, s -> r or (Math.round((canal(c, s) + (1 - canal(c, s)) * parte) * 255).toInt() shl s) }

/** El color pedido, aclarado lo justo para que se distinga sobre los paneles oscuros. */
fun legible(c: Int, minimo: Double): Int = (0..20).map { aclarar(c, it / 20.0) }.first { contraste(it, 0xFF25232C.toInt()) >= minimo }

/** Negro o blanco, el que mejor se lea encima. */
fun encima(c: Int) = if (contraste(c, -1) >= 4.5 || contraste(c, -1) > contraste(c, 0xFF shl 24)) -1 else 0xFF shl 24

/** Cuánto hay que oscurecer, como mínimo, un fondo con ese brillo (0 a 1) para que se lean las letras grises. */
fun veloMinimo(brillo: Float) = (1 - .16f / brillo.coerceAtLeast(.001f)).coerceIn(0f, 1f)
