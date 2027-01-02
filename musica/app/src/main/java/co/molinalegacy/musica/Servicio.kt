package co.molinalegacy.musica

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Mantiene la música sonando con la pantalla apagada y los controles en la notificación y los audífonos. */
@OptIn(UnstableApi::class)
class Servicio : MediaSessionService() {
    private var sesion: MediaSession? = null
    private val disco = Executors.newSingleThreadExecutor()
    private lateinit var vigia: Vigia
    private lateinit var dormilon: Dormilon
    private lateinit var tecnico: Tecnico
    /** Cuándo sonó por última vez cada canción, para el aleatorio. */
    private val ultimas = ConcurrentHashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, Fabrica(this))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true) // si se desconectan los audífonos, pausa
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val memoria = Memoria.de(this)
        vigia = Vigia(player, Contador(System::currentTimeMillis) { e ->
            ultimas[e.clave] = e.inicio
            disco.execute { memoria.guardar(e) }
        })
        player.addListener(vigia)
        val barajador = Barajador(player, ultimas)
        player.addListener(barajador)
        Mesa.cargar(this)
        tecnico = Tecnico(this, player, barajador, memoria)
        player.addListener(tecnico)
        player.addListener(Mezclador(player, memoria))
        dormilon = Dormilon(player) { sesion?.setSessionExtras(Bundle().apply { putLong("dormir", it) }) }
        player.addListener(dormilon)
        disco.execute { memoria.escuchas(System.currentTimeMillis() - 7 * DIA).forEach { ultimas.merge(it.clave, it.inicio, ::maxOf) } }
        leerCola(this)?.let {
            player.setMediaItems(it.mediaItems.map { i -> i.conCruce() }, it.startIndex, it.startPositionMs)
            player.prepare()
        }
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) guardarCola(p, e.contains(Player.EVENT_TIMELINE_CHANGED))
            }
        })
        setMediaNotificationProvider(avisos(this))
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, Principal::class.java), PendingIntent.FLAG_IMMUTABLE)
        sesion = MediaSession.Builder(this, player).setSessionActivity(abrir).setCallback(Respuestas()).build()
    }

    override fun onGetSession(c: MediaSession.ControllerInfo) = sesion

    override fun onDestroy() {
        sesion?.run {
            vigia.cerrar()
            dormilon.poner(0, false)
            tecnico.cerrar()
            guardarCola(player, false)
            player.release()
            release()
        }
        sesion = null
        disco.shutdown()
        super.onDestroy()
    }

    /** «Mi mezcla» no se acaba: cuando quedan pocas, agrega más según lo que usted acaba de oír o saltar. */
    private inner class Mezclador(private val player: ExoPlayer, private val memoria: Memoria) : Player.Listener {
        private val principal = Handler(Looper.getMainLooper())
        private var ocupado = false

        override fun onEvents(p: Player, e: Player.Events) {
            if (!e.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) return
            if (ocupado || !player.isPlaying || player.currentMediaItem?.mezcla != true || player.mediaItemCount - player.currentMediaItemIndex > 5) return
            ocupado = true
            val cola = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).clave }
            disco.execute {
                val mas = runCatching { recomendador(this@Servicio, memoria).mezcla(15, cola.last(), cola) }.getOrDefault(emptyList())
                principal.post {
                    ocupado = false
                    if (sesion == null || player.currentMediaItem?.mezcla != true) return@post
                    player.addMediaItems(mas.map { it.cancion.aItem(mezcla = true).conCruce() })
                    if (player.currentMediaItemIndex > 100) player.removeMediaItems(0, player.currentMediaItemIndex - 50)
                }
            }
        }
    }

    private inner class Respuestas : MediaSession.Callback {
        // El temporizador solo lo maneja esta app, no cualquier otra que se conecte a la música.
        override fun onConnect(s: MediaSession, c: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            if (c.packageName != packageName) super.onConnect(s, c)
            else MediaSession.ConnectionResult.AcceptedResultBuilder(s)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(SessionCommand(DORMIR, Bundle.EMPTY)).build()).build()

        override fun onCustomCommand(s: MediaSession, c: MediaSession.ControllerInfo, orden: SessionCommand, datos: Bundle): ListenableFuture<SessionResult> {
            if (orden.customAction != DORMIR) return super.onCustomCommand(s, c, orden, datos)
            dormilon.poner(datos.getInt("minutos"), datos.getBoolean("acabar"))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        // El archivo no viaja con la canción entre la pantalla y el servicio: hay que volver a ponerlo.
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: List<MediaItem>): ListenableFuture<List<MediaItem>> =
            Futures.immediateFuture(items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build().conCruce() })

        override fun onPlaybackResumption(s: MediaSession, c: MediaSession.ControllerInfo): ListenableFuture<MediaItemsWithStartPosition> =
            leerCola(this@Servicio)?.let { Futures.immediateFuture(MediaItemsWithStartPosition(it.mediaItems.map { i -> i.conCruce() }, it.startIndex, it.startPositionMs)) } ?: Futures.immediateFailedFuture(UnsupportedOperationException())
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

/** La notificación con los controles, con la M de Molina Music arriba en la barra. */
@OptIn(UnstableApi::class)
fun avisos(c: Context) = DefaultMediaNotificationProvider(c).apply { setSmallIcon(R.drawable.logo_mini) }

/** Tiene listo lo que el sonido necesita de cada canción: qué tan duro suena y el final para mezclar. */
@OptIn(UnstableApi::class)
class Tecnico(
    private val ctx: Context, private val player: ExoPlayer, private val barajador: Barajador, private val memoria: Memoria,
    private val medir: (Uri, Long) -> Float? = { u, d -> medir(ctx, u, d) }, private val leerCola: (Uri, Long, Int) -> Cola? = { u, c, s -> leerCola(ctx, u, c, s) },
    private val leerAdelanto: (MediaItem, MediaItem, Int) -> Adelanto? = Casamentero(ctx)::adelanto,
    private val leerFrase: (MediaItem, Int) -> Adelanto? = Casamentero(ctx)::frase,
) : Player.Listener {
    private val principal = Handler(Looper.getMainLooper())
    private val taller = Executors.newSingleThreadExecutor { r -> Thread(r, "taller").apply { priority = Thread.MIN_PRIORITY } }
    private val volumenes = ConcurrentHashMap<String, Float>()
    private val imposibles = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var turno = 0
    @Volatile private var pareja = ""
    private val locutora = Locutora(ctx)

    init {
        taller.execute { volumenes.putAll(memoria.volumenes()); principal.post(::empujar) }
        Mesa.cola = null; Mesa.adelanto = null; Mesa.asomado = null
        Mesa.alCambiar = { antes -> if (antes.cruce != Mesa.sonido.cruce) cambiarCruce(); empujar(); if (antes.cruce != Mesa.sonido.cruce || antes.parejo != Mesa.sonido.parejo || antes.adelanto != Mesa.sonido.adelanto || antes.locucion != Mesa.sonido.locucion) alistar() }
    }

    override fun onMediaItemTransition(item: MediaItem?, razon: Int) {
        if (Mesa.asomado?.voz == true) locutora.hablo()
        Mesa.asomado = null
        if (razon == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || razon == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) locutora.paso()
        Mesa.cola = null; if (!pareja.startsWith("${item?.mediaId}>")) { Mesa.adelanto = null; pareja = "" }; empujar(); Mesa.vuelta++; alistar()
    }
    override fun onTimelineChanged(t: Timeline, razon: Int) { if (razon == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) { empujar(); alistar() } }
    override fun onShuffleModeEnabledChanged(si: Boolean) { empujar(); alistar() }
    override fun onRepeatModeChanged(modo: Int) { empujar(); alistar() }

    private fun siguiente() = (if (player.repeatMode == Player.REPEAT_MODE_ONE) player.currentMediaItemIndex else player.nextMediaItemIndex).takeIf { it in 0 until player.mediaItemCount }?.let(player::getMediaItemAt)
    private fun fuerza(i: MediaItem?) = if (i == null || i.voz || !Mesa.sonido.parejo) 1f else fuerzaPara(volumenes[i.clave])
    private fun empujar() { Mesa.fuerza = fuerza(player.currentMediaItem); Mesa.fuerzaSiguiente = fuerza(siguiente()) }

    private fun alistar() {
        val este = ++turno
        val actual = player.currentMediaItem ?: return
        val s = Mesa.sonido
        val uri = actual.localConfiguration?.uri ?: return
        val corte = actual.clippingConfiguration.endPositionMs
        if (s.cruce > 0 && corte != C.TIME_END_OF_SOURCE && Mesa.cola == null) taller.execute {
            if (este != turno) return@execute
            // Un segundo de más: la duración que dice el teléfono no siempre es exacta.
            val cola = leerCola(uri, corte, s.cruce + 1)
            if (cola == null) Mesa.sinCola += actual.mediaId
            principal.post { if (player.currentMediaItem?.mediaId == actual.mediaId && Mesa.sonido.cruce == s.cruce) Mesa.cola = cola }
        }
        if (s.parejo) listOfNotNull(actual, siguiente()).filter { !it.voz && !volumenes.containsKey(it.clave) && it.clave !in imposibles }.forEach { i ->
            taller.execute {
                if (este != turno || volumenes.containsKey(i.clave)) return@execute
                val v = medir(i.localConfiguration?.uri ?: return@execute, i.duracion)
                if (v == null) imposibles += i.clave else { volumenes[i.clave] = v; memoria.guardarVolumen(i.clave, v) }
                principal.post(::empujar)
            }
        }
        adelantar(actual)
    }

    /** Escoge el pedazo de la que sigue que se va a asomar. Si la siguiente cambia, se busca otra vez. */
    private fun adelantar(actual: MediaItem) {
        val sig = siguiente()
        val seg = Mesa.sonido.adelanto
        // En la canción que le toca a la voz no hay adelanto: se enredarían.
        val frase = if (actual.voz || actual.duracion < 90_000) null else locutora.frase(Mesa.sonido.locucion)
        val par = if (frase != null) "${actual.mediaId}>voz>$frase" else if (sig == null || seg == 0 || actual.voz || sig.voz || sig.clave == actual.clave || minOf(actual.duracion, sig.duracion) < 90_000) "" else "${actual.mediaId}>${sig.mediaId}>$seg"
        if (par == pareja) return
        pareja = par; Mesa.adelanto = null
        if (par.isNotEmpty()) taller.execute {
            if (par != pareja) return@execute
            val a = runCatching { if (frase != null) leerFrase(actual, frase) else leerAdelanto(actual, sig!!, seg) }.getOrNull()
            principal.post { if (par == pareja) Mesa.adelanto = a }
        }
    }

    /** La que suena no se toca, para no interrumpirla: el cambio se oye desde la siguiente. */
    private fun cambiarCruce() {
        val n = player.mediaItemCount; val i = player.currentMediaItemIndex
        if (n < 2) return
        barajador.sinRevolver {
            fun tramo(a: Int, z: Int) { if (a < z) player.replaceMediaItems(a, z, (a until z).map { player.getMediaItemAt(it).conCruce() }) }
            tramo(i + 1, n); tramo(0, i)
        }
    }

    fun cerrar() { if (Mesa.asomado?.voz == true) locutora.hablo(); turno++; pareja = ""; Mesa.alCambiar = null; Mesa.cola = null; Mesa.adelanto = null; Mesa.asomado = null; Mesa.fuerza = 1f; Mesa.fuerzaSiguiente = 1f; taller.shutdown() }
}

/** Para mezclar, la canción se corta unos segundos antes: ese final suena encima de la siguiente. */
fun MediaItem.conCruce(segundos: Int = Mesa.sonido.cruce): MediaItem {
    val fin = if (segundos > 0 && !voz && duracion >= 45_000 && mediaId !in Mesa.sinCola) duracion - segundos * 1000L else C.TIME_END_OF_SOURCE
    return if (clippingConfiguration.endPositionMs == fin) this else buildUpon().setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(fin).build()).build()
}

const val DORMIR = "dormir"
const val AL_ACABAR = -1L

/** El temporizador: baja el volumen de a poco y pausa, o espera a que acabe la canción. */
@OptIn(UnstableApi::class)
class Dormilon(private val player: ExoPlayer, private val avisar: (Long) -> Unit) : Player.Listener {
    private val reloj = Handler(Looper.getMainLooper())
    private var hasta = 0L
    private var acabar = false

    fun poner(minutos: Int, acabar: Boolean) {
        reloj.removeCallbacksAndMessages(null)
        player.pauseAtEndOfMediaItems = false
        player.volume = 1f
        this.acabar = acabar
        hasta = if (minutos > 0) SystemClock.elapsedRealtime() + minutos * 60_000L else 0
        if (hasta > 0) { programar(); avisar(hasta) } else if (acabar) esperar() else avisar(0)
    }

    private fun programar() {
        reloj.removeCallbacksAndMessages(null)
        reloj.postDelayed(::vencer, hasta - SystemClock.elapsedRealtime())
    }

    private fun vencer() {
        if (!player.playWhenReady) poner(0, false) else if (acabar) esperar() else { hasta = 0; bajar(20) }
    }

    private fun esperar() { hasta = 0; player.pauseAtEndOfMediaItems = true; avisar(AL_ACABAR) }

    private fun bajar(n: Int) {
        if (n == 0) { player.pause(); poner(0, false); return }
        player.volume = n / 20f
        reloj.postDelayed({ bajar(n - 1) }, 250)
    }

    /** Con la música en pausa el teléfono se duerme y el reloj se atrasa: al volver a sonar se pone al día. */
    override fun onIsPlayingChanged(suena: Boolean) {
        if (suena && hasta > 0) if (SystemClock.elapsedRealtime() >= hasta) poner(0, false) else programar()
    }

    override fun onPlayWhenReadyChanged(si: Boolean, razon: Int) { if (razon == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) poner(0, false) }
    override fun onPlaybackStateChanged(estado: Int) { if (estado == Player.STATE_ENDED) poner(0, false) }
}

fun recomendador(ctx: Context, memoria: Memoria, canciones: List<Cancion> = carpetasOcultas(ctx).let { o -> leerBiblioteca(ctx).filter { it.carpeta !in o } }): Recomendador {
    val ahora = System.currentTimeMillis()
    return Recomendador(canciones, memoria.escuchas(ahora - 400 * DIA), memoria.favoritas(), memoria.vetadas(), ahora)
}

/** Reemplaza el azar simple por [barajar] y respeta «que suene después de esta» también en aleatorio. */
@OptIn(UnstableApi::class)
class Barajador(private val player: ExoPlayer, private val ultimas: Map<String, Long>) : Player.Listener {
    private var orden = emptyList<Any>()
    private var callado = false

    private fun uids() = player.currentTimeline.let { t -> val v = Timeline.Window(); (0 until t.windowCount).map { t.getWindow(it, v).uid } }

    /** Para cambiar los mismos puestos por dentro sin que se revuelva el aleatorio. */
    fun sinRevolver(accion: () -> Unit) {
        val puestos = uids().withIndex().associate { it.value to it.index }
        val indices = orden.mapNotNull { puestos[it] }
        callado = true
        try { accion() } finally { callado = false }
        if (!player.shuffleModeEnabled || indices.size != player.mediaItemCount) return
        val nuevas = uids()
        orden = indices.map { nuevas[it] }
        player.setShuffleOrder(DefaultShuffleOrder(indices.toIntArray(), System.nanoTime()))
    }

    override fun onShuffleModeEnabledChanged(si: Boolean) { orden = emptyList(); ordenar() }
    override fun onTimelineChanged(t: Timeline, razon: Int) { if (razon == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) ordenar() }

    private fun ordenar() {
        val t = player.currentTimeline
        if (callado || !player.shuffleModeEnabled || t.isEmpty) return
        val v = Timeline.Window()
        val cola = (0 until t.windowCount).map { t.getWindow(it, v).uid }
        val puesto = cola.withIndex().associate { it.value to it.index }
        val actual = player.currentMediaItemIndex
        val quedan = orden.filter { it in puesto }
        val nuevo = if (quedan.isEmpty()) {
            val items = cola.indices.map { player.getMediaItemAt(it) }
            barajar(items.map { it.clave }, items.map { "${it.mediaMetadata.artist}" }, actual, ultimas, System.currentTimeMillis()).map { cola[it] }
        } else {
            val (seguidas, otras) = cola.filter { it !in quedan.toHashSet() }.partition { puesto.getValue(it) == actual + 1 }
            val corte = quedan.indexOf(cola[actual]) + 1
            quedan.take(corte) + seguidas + quedan.drop(corte) + otras
        }
        if (nuevo == orden) return // el cambio lo hicimos nosotros
        orden = nuevo
        player.setShuffleOrder(DefaultShuffleOrder(IntArray(nuevo.size) { puesto.getValue(nuevo[it]) }, System.nanoTime()))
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

/** Hace parte de «Mi mezcla», que sigue sola. */
val MediaItem.mezcla: Boolean get() = mediaMetadata.extras?.getBoolean("mezcla") ?: false

fun Cancion.aItem(mezcla: Boolean = false): MediaItem = item(id.toString(), uri, titulo, artista, album, clave, duracion, voz, mezcla)

private fun item(id: String, uri: Uri, titulo: String, artista: String, album: String, clave: String, duracion: Long, voz: Boolean, mezcla: Boolean): MediaItem =
    MediaItem.Builder().setMediaId(id).setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(titulo).setArtist(artista).setAlbumTitle(album)
                .setExtras(Bundle().apply { putString("clave", clave); putLong("duracion", duracion); putBoolean("voz", voz); putBoolean("mezcla", mezcla) }).build(),
        ).build()

fun aTexto(items: List<MediaItem>): String = JSONArray().apply {
    items.forEach { i ->
        val m = i.mediaMetadata
        put(JSONObject().put("id", i.mediaId).put("uri", i.requestMetadata.mediaUri.toString()).put("t", "${m.title}").put("a", "${m.artist}").put("l", "${m.albumTitle}").put("c", i.clave).put("d", i.duracion).put("v", i.voz).put("m", i.mezcla))
    }
}.toString()

fun deTexto(texto: String): List<MediaItem> = JSONArray(texto).let { a ->
    (0 until a.length()).map { n ->
        val o = a.getJSONObject(n)
        item(o.getString("id"), Uri.parse(o.getString("uri")), o.getString("t"), o.getString("a"), o.getString("l"), o.getString("c"), o.getLong("d"), o.getBoolean("v"), o.optBoolean("m"))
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
