package co.molinalegacy.musica

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Mantiene la música sonando con la pantalla apagada y los controles en la notificación y los audífonos. */
@OptIn(UnstableApi::class)
class Servicio : MediaSessionService() {
    private var sesion: MediaSession? = null
    private val disco = Executors.newSingleThreadExecutor()
    private lateinit var vigia: Vigia

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true) // si se desconectan los audífonos, pausa
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val memoria = Memoria.de(this)
        vigia = Vigia(player, Contador(System::currentTimeMillis) { e -> disco.execute { memoria.guardar(e) } })
        player.addListener(vigia)
        leerCola(this)?.let {
            player.setMediaItems(it.mediaItems, it.startIndex, it.startPositionMs)
            player.prepare()
        }
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) guardarCola(p, e.contains(Player.EVENT_TIMELINE_CHANGED))
            }
        })
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, Principal::class.java), PendingIntent.FLAG_IMMUTABLE)
        sesion = MediaSession.Builder(this, player).setSessionActivity(abrir).setCallback(Respuestas()).build()
    }

    override fun onGetSession(c: MediaSession.ControllerInfo) = sesion

    override fun onDestroy() {
        sesion?.run {
            vigia.cerrar()
            guardarCola(player, false)
            player.release()
            release()
        }
        sesion = null
        disco.shutdown()
        super.onDestroy()
    }

    private inner class Respuestas : MediaSession.Callback {
        // El archivo no viaja con la canción entre la pantalla y el servicio: hay que volver a ponerlo.
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: List<MediaItem>): ListenableFuture<List<MediaItem>> =
            Futures.immediateFuture(items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() })

        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo): ListenableFuture<MediaItemsWithStartPosition> =
            leerCola(this@Servicio)?.let { Futures.immediateFuture(it) } ?: Futures.immediateFailedFuture(UnsupportedOperationException())
    }

    private fun guardarCola(p: Player, todo: Boolean) {
        val prefs = getSharedPreferences(COLA, Context.MODE_PRIVATE).edit()
        if (todo) {
            val items = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
            disco.execute { getSharedPreferences(COLA, Context.MODE_PRIVATE).edit().putString("items", aTexto(items)).apply() }
        }
        prefs.putInt("indice", p.currentMediaItemIndex).putLong("posicion", p.currentPosition).apply()
    }
}

/** Escucha al reproductor y le cuenta al [Contador] lo que pasa. */
class Vigia(private val player: Player, private val contador: Contador) : Player.Listener {
    private var errores = 0

    private fun abrir() {
        val item = player.currentMediaItem ?: return
        if (!item.voz) contador.abrir(item.clave, item.duracion)
    }

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
        contador.cerrar(
            when {
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> Fin.COMPLETA
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && (item == null || !contador.esRegreso(item.clave)) -> Fin.SALTO
                else -> Fin.CAMBIO
            },
        )
        if (player.isPlaying) { abrir(); contador.suena() }
    }

    override fun onIsPlayingChanged(suena: Boolean) {
        if (suena) {
            errores = 0
            if (!contador.abierta) abrir()
            contador.suena()
        } else contador.pausa()
    }

    override fun onPlaybackStateChanged(estado: Int) {
        if (estado == Player.STATE_ENDED) contador.cerrar(Fin.COMPLETA)
    }

    /** Archivo borrado o dañado: sigue con la próxima, sin quedarse dando vueltas. */
    override fun onPlayerError(error: PlaybackException) {
        if (player.hasNextMediaItem() && ++errores <= 20) {
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    fun cerrar() = contador.cerrar(Fin.CORTE)
}

private const val COLA = "cola"

val MediaItem.clave: String get() = mediaMetadata.extras?.getString("clave") ?: mediaId
val MediaItem.duracion: Long get() = mediaMetadata.extras?.getLong("duracion") ?: 0L
val MediaItem.voz: Boolean get() = mediaMetadata.extras?.getBoolean("voz") ?: false

fun Cancion.aItem(): MediaItem = item(id.toString(), uri, titulo, artista, album, clave, duracion, voz)

private fun item(id: String, uri: Uri, titulo: String, artista: String, album: String, clave: String, duracion: Long, voz: Boolean): MediaItem =
    MediaItem.Builder().setMediaId(id).setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(titulo).setArtist(artista).setAlbumTitle(album)
                .setExtras(Bundle().apply { putString("clave", clave); putLong("duracion", duracion); putBoolean("voz", voz) }).build(),
        ).build()

fun aTexto(items: List<MediaItem>): String = JSONArray().apply {
    items.forEach { i ->
        val m = i.mediaMetadata
        put(JSONObject().put("id", i.mediaId).put("uri", i.requestMetadata.mediaUri.toString()).put("t", "${m.title}").put("a", "${m.artist}").put("l", "${m.albumTitle}").put("c", i.clave).put("d", i.duracion).put("v", i.voz))
    }
}.toString()

fun deTexto(texto: String): List<MediaItem> = JSONArray(texto).let { a ->
    (0 until a.length()).map { n ->
        val o = a.getJSONObject(n)
        item(o.getString("id"), Uri.parse(o.getString("uri")), o.getString("t"), o.getString("a"), o.getString("l"), o.getString("c"), o.getLong("d"), o.getBoolean("v"))
    }
}

@OptIn(UnstableApi::class)
private fun leerCola(ctx: Context): MediaItemsWithStartPosition? {
    val p = ctx.getSharedPreferences(COLA, Context.MODE_PRIVATE)
    val items = runCatching { deTexto(p.getString("items", null) ?: return null) }.getOrNull()
    if (items.isNullOrEmpty()) return null
    val i = p.getInt("indice", 0)
    return if (i in items.indices) MediaItemsWithStartPosition(items, i, p.getLong("posicion", 0)) else MediaItemsWithStartPosition(items, 0, 0)
}
