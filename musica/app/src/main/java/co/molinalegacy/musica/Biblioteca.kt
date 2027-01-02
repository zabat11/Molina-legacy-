package co.molinalegacy.musica

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore.Audio.Media

/** Lee la música que ya está en el teléfono. Omite tonos y audios de menos de 30 segundos. */
fun leerBiblioteca(ctx: Context): List<Cancion> {
    val columnas = arrayOf(Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.DURATION, Media.DATE_ADDED, Media.TRACK, Media.DISPLAY_NAME, Media.RELATIVE_PATH) +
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
            val genero = (if (Build.VERSION.SDK_INT >= 30) f.getString(9) else null)?.takeUnless { it.isBlank() || it == "<unknown>" } ?: GENERO_DESCONOCIDO
            lista += Cancion(
                id, ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id), titulo, artista, album,
                f.getLong(4), f.getLong(5), f.getInt(6), f.getString(8)?.trim('/').orEmpty(), genero, voz,
            )
        }
    }
    return lista
}
