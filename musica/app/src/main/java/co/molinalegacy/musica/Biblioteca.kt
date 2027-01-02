package co.molinalegacy.musica

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore.Audio.Media

private fun sucio(t: String?, a: String?, titulo: String, artista: String): String? {
    val sinArtista = a.isNullOrBlank() || a == "<unknown>"
    return if (t?.trim() == titulo && (!sinArtista || artista == ARTISTA_DESCONOCIDO)) null else t.orEmpty() + if (sinArtista) "" else " · $a"
}

private const val OCULTAS = "ocultas"
fun carpetasOcultas(ctx: Context): Set<String> = ctx.getSharedPreferences(OCULTAS, Context.MODE_PRIVATE).getStringSet(OCULTAS, null).orEmpty().toSet()
fun ocultarCarpetas(ctx: Context, c: Set<String>) = ctx.getSharedPreferences(OCULTAS, Context.MODE_PRIVATE).edit().putStringSet(OCULTAS, c).apply()

/** El orden que escogió para su biblioteca: se queda así aunque cierre la app. */
fun ordenGuardado(ctx: Context): Orden = ctx.getSharedPreferences("biblioteca", Context.MODE_PRIVATE).getString("orden", null).let { n -> Orden.entries.firstOrNull { it.name == n } ?: Orden.TITULO }
fun guardarOrden(ctx: Context, o: Orden) = ctx.getSharedPreferences("biblioteca", Context.MODE_PRIVATE).edit().putString("orden", o.name).apply()

/** Lee la música que ya está en el teléfono. Omite tonos y audios de menos de 30 segundos. */
fun leerBiblioteca(ctx: Context): List<Cancion> {
    val columnas = arrayOf(Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.DURATION, Media.DATE_ADDED, Media.TRACK, Media.DISPLAY_NAME, Media.RELATIVE_PATH, Media.SIZE, Media.MIME_TYPE) +
        if (Build.VERSION.SDK_INT >= 30) arrayOf(Media.GENRE) else emptyArray()
    val lista = ArrayList<Cancion>()
    ctx.contentResolver.query(
        Media.EXTERNAL_CONTENT_URI, columnas, "${Media.IS_MUSIC} != 0 AND ${Media.DURATION} >= 30000", null, null,
    )?.use { f ->
        while (f.moveToNext()) {
            val id = f.getLong(0)
            val archivo = f.getString(7) ?: ""
            val voz = esVoz(f.getString(1), archivo)
            val (titulo, artista) = if (voz) presentarVoz(f.getString(1) ?: archivo) to "ElevenLabs" else presentar(f.getString(1), f.getString(2), archivo)
            val album = f.getString(3)?.takeUnless { it.isBlank() || it == "<unknown>" } ?: ALBUM_DESCONOCIDO
            val genero = (if (Build.VERSION.SDK_INT >= 30) f.getString(11) else null)?.takeUnless { it.isBlank() || it == "<unknown>" } ?: GENERO_DESCONOCIDO
            lista += Cancion(
                id, ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id), titulo, artista, album,
                f.getLong(4), f.getLong(5), f.getInt(6), f.getString(8)?.trim('/').orEmpty(), genero, voz, f.getLong(9), f.getString(10) == "audio/mpeg",
                sucio(f.getString(1), f.getString(2), titulo, artista).takeUnless { voz },
            )
        }
    }
    return lista
}
