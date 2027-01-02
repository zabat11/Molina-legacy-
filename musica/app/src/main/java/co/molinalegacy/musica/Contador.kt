package co.molinalegacy.musica

/** Cómo terminó una escucha. CORTE es provisional: pausó y puede seguir. */
enum class Fin { COMPLETA, SALTO, CAMBIO, CORTE }

data class Escucha(
    val inicio: Long,
    val clave: String,
    val escuchado: Long,
    val duracion: Long,
    val fin: Fin,
    val anterior: String?,
) {
    /** Medio minuto, o media canción si es corta. */
    val cuenta get() = escuchado >= minOf(30_000, duracion / 2).coerceAtLeast(1)
}

/**
 * Mide cuánto suena de verdad cada canción: no cuenta las pausas ni lo que se adelanta.
 * Cada pausa entrega un avance con el mismo [Escucha.inicio], así no se pierde si Android cierra la app.
 */
class Contador(private val ahora: () -> Long, private val guardar: (Escucha) -> Unit) {
    private var clave: String? = null
    private var duracion = 0L
    private var inicio = 0L
    private var acumulado = 0L
    private var desde: Long? = null
    private var anterior: String? = null
    private var ultima: String? = null
    private var ultimaFin = 0L

    val abierta get() = clave != null

    fun abrir(clave: String, duracion: Long) {
        cerrar(Fin.CAMBIO)
        this.clave = clave
        this.duracion = duracion
        acumulado = 0
        val t = ahora()
        inicio = t
        anterior = ultima?.takeIf { t - ultimaFin < 30 * 60_000 }
    }

    fun suena() {
        if (abierta && desde == null) {
            desde = ahora()
            if (acumulado == 0L) inicio = desde!!
        }
    }

    fun pausa() {
        sumar()
        entregar(Fin.CORTE)
    }

    fun cerrar(fin: Fin) {
        val c = clave ?: return
        sumar()
        if (entregar(fin)) { ultima = c; ultimaFin = ahora() }
        clave = null
    }

    /** Volver a la canción de antes no es rechazar la actual. */
    fun esRegreso(nueva: String) = nueva == ultima

    private fun sumar() {
        desde?.let { acumulado += ahora() - it }
        desde = null
    }

    private fun entregar(fin: Fin): Boolean {
        val c = clave ?: return false
        if (acumulado < 1000) return false // solo iba de paso
        guardar(Escucha(inicio, c, acumulado, duracion, fin, anterior))
        return true
    }
}
