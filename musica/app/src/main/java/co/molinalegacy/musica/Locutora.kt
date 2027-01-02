package co.molinalegacy.musica

import android.content.Context
import kotlin.random.Random

const val FRASES = 60
/** Las primeras son las que nombran la marca. */
const val DE_LA_MARCA = 6

fun archivoDeFrase(n: Int) = "frases/%02d.ogg".format(java.util.Locale.ROOT, n)

/** El orden de las frases: revueltas, pero con las de la marca repartidas para que no caigan juntas. */
fun ordenDeFrases(azar: Random = Random.Default): List<Int> {
    val marca = listOf(1) + (2..DE_LA_MARCA).shuffled(azar)
    return marca.zip((DE_LA_MARCA + 1..FRASES).shuffled(azar).chunked((FRASES - DE_LA_MARCA) / DE_LA_MARCA)).flatMap { (m, otras) -> listOf(m) + otras }
}

/** Lleva la cuenta de cuándo le toca hablar a la voz y qué frase sigue. Se acuerda aunque se cierre la app. */
class Locutora(ctx: Context) {
    private val p = ctx.getSharedPreferences("locucion", Context.MODE_PRIVATE)
    private var pasaron = p.getInt("pasaron", CADA.max()) // recién instalada habla en la primera
    private var quedan = p.getString("quedan", "")!!.split(",").mapNotNull { it.toIntOrNull() }.filter { it in 1..FRASES }

    /** La frase que va en la canción que está sonando, o null si todavía no toca. */
    fun frase(cada: Int): Int? {
        if (cada == 0 || pasaron < CADA[cada] - 1) return null
        if (quedan.isEmpty()) { quedan = ordenDeFrases(); guardar() }
        return quedan.first()
    }

    /** Terminó una canción. */
    fun paso() { pasaron = (pasaron + 1).coerceAtMost(CADA.max()); guardar() }

    /** Ya habló: se gasta la frase y la cuenta vuelve a empezar. */
    fun hablo() { quedan = quedan.drop(1); pasaron = -1; guardar() }

    private fun guardar() = p.edit().putInt("pasaron", pasaron).putString("quedan", quedan.joinToString(",")).apply()
}
