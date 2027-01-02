package co.molinalegacy.musica

import android.net.Uri
import java.text.Normalizer

data class Cancion(
    val id: Long,
    val uri: Uri,
    val titulo: String,
    val artista: String,
    val album: String,
    val duracion: Long,
    val agregada: Long = 0,
    val pista: Int = 0,
    val carpeta: String = "",
    val genero: String = GENERO_DESCONOCIDO,
    /** Audio de voz generado, no música: va aparte y la app no aprende de él. */
    val voz: Boolean = false,
    val bytes: Long = 0,
    val mp3: Boolean = false,
    /** Cómo está escrito dentro del archivo, cuando la app lo muestra mejor. */
    val escrito: String? = null,
) {
    /** Kilobits por segundo, más o menos. */
    val calidad get() = if (duracion > 0) (bytes * 8 / duracion).toInt() else 0
    /** Identifica la canción aunque el archivo cambie de carpeta; el id de Android cambia. */
    val clave = "${sinTildes(titulo)}|${sinTildes(artista)}|${duracion / 1000}"
    val buscable = sinTildes("$titulo $artista $album")
}

const val ARTISTA_DESCONOCIDO = "Artista desconocido"
const val GENERO_DESCONOCIDO = "Sin género"
const val ALBUM_DESCONOCIDO = "Sin álbum"

private val marcas = Regex("\\p{M}+")
fun sinTildes(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(marcas, "").lowercase().trim()

fun filtrar(canciones: List<Cancion>, texto: String): List<Cancion> {
    val palabras = sinTildes(texto).split(' ').filter { it.isNotEmpty() }
    return canciones.filter { c -> palabras.all { it in c.buscable } }
}

private val ruido = Regex("""\s*[(\[][^)\]]*\b(official|oficial|video|audio|lyrics?|letra|mp3|kbps|hd|hq|4k|visualizer)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
private val desconocido = setOf("", "<unknown>", "unknown", "unknown artist")

/** Título y artista presentables. Muchos MP3 no traen etiquetas y el nombre es "Artista - Título (Video Oficial)". */
fun presentar(titulo: String?, artista: String?, archivo: String): Pair<String, String> {
    val base = (titulo?.trim().takeUnless { it.isNullOrEmpty() } ?: archivo.substringBeforeLast('.')).replace('_', ' ')
    val limpio = base.replace(ruido, "").trim().ifEmpty { base.trim() }
    val conocido = artista?.trim().orEmpty().takeUnless { it.lowercase() in desconocido }
    if (conocido != null) return limpio to conocido
    val partes = limpio.split(" - ", limit = 2).map { it.trim() }
    val numerada = partes[0].all { it.isDigit() }
    return when {
        partes.size == 2 && partes.all { it.isNotEmpty() } && !numerada -> partes[1] to partes[0]
        partes.size == 2 && numerada && partes[1].isNotEmpty() -> partes[1] to ARTISTA_DESCONOCIDO
        else -> limpio to ARTISTA_DESCONOCIDO
    }
}

fun esVoz(titulo: String?, archivo: String) = listOf(titulo.orEmpty(), archivo).any { it.startsWith("ElevenLabs", ignoreCase = true) }

/** "ElevenLabs_audio_elevenlabs-v4_[serious] Vas d_2026-12-31" → "Vas d · 2026-12-31" */
fun presentarVoz(titulo: String): String {
    val t = titulo.replace(Regex("^ElevenLabs_(audio_)?(elevenlabs-)?(v\\d+_)?", RegexOption.IGNORE_CASE), "").replace(Regex("\\[[^]]*]"), "").substringBeforeLast(".mp3")
    return t.split('_').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { titulo }
}

fun tiempo(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun cuantas(n: Int) = if (n == 1) "1 canción" else "$n canciones"
