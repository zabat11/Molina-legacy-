package co.molinalegacy.musica

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

private const val FOTO = "fondo-"
private const val RESPALDO = "respaldo-"

enum class Orden(val nombre: String) { TITULO("Por título"), ARTISTA("Por artista"), RECIENTES("Agregadas hace poco") }

/** La música del teléfono ya organizada. */
class Coleccion(todas: List<Cancion>, val ocultas: Set<String> = emptySet()) {
    /** También las de carpetas ocultas. */
    val todasLasCarpetas = grupos(todas.filter { !it.voz }) { it.carpeta }
    val musica = todas.filter { !it.voz && it.carpeta !in ocultas }.sortedBy { sinTildes(it.titulo) }
    val voces = todas.filter { it.voz && it.carpeta !in ocultas }.sortedByDescending { it.agregada }
    val nuevas = musica.sortedByDescending { it.agregada }.take(100)
    val artistas = grupos(musica) { it.artista }
    val albumes = grupos(musica.sortedBy { it.pista }) { it.album }
    val carpetas = grupos(musica) { it.carpeta }
    val generos = grupos(musica) { it.genero }
    val repetidas = repetidas(musica)
    val porCorregir = musica.filter { it.mp3 && it.escrito != null }
    private val porClave = musica.associateBy { it.clave }
    private val porId = todas.associateBy { it.id.toString() }

    fun de(claves: List<String>) = claves.mapNotNull { porClave[it] }
    fun clave(c: String) = porClave[c]
    fun id(id: String) = porId[id]

    private fun grupos(l: List<Cancion>, por: (Cancion) -> String) =
        l.groupBy(por).toList().sortedWith(compareBy({ it.first.startsWith("Sin ") || it.first == ARTISTA_DESCONOCIDO }, { sinTildes(it.first) }))
}

data class Recuerdos(val favoritas: List<String> = emptyList(), val listas: List<Lista> = emptyList(), val vetadas: List<String> = emptyList(), val resumen: Resumen = Resumen(0, 0, 0, emptyList(), emptyList()))

/** Lo que la app propone en este momento. */
data class Propuestas(val momento: String = "", val ahora: List<Sugerencia> = emptyList(), val haceRato: List<Sugerencia> = emptyList(), val escuchadas: Int = 0)

data class Sonando(
    val cancion: Cancion? = null,
    val suena: Boolean = false,
    val aleatorio: Boolean = false,
    val repetir: Int = Player.REPEAT_MODE_OFF,
    /** Cuándo se apaga sola la música (reloj del teléfono encendido), [AL_ACABAR] o 0 si no hay temporizador. */
    val dormir: Long = 0,
)

/** Lo que la pantalla necesita saber y puede pedir. Las pruebas usan uno de mentira. */
interface Mando {
    val sonando: Sonando
    val posicion: Long
    fun tocar(canciones: List<Cancion>, desde: Int, mezcla: Boolean = false)
    /** Arranca «Mi mezcla», que no se acaba. */
    fun miMezcla()
    fun mezclar(canciones: List<Cancion>)
    fun alternar()
    fun siguiente()
    fun anterior()
    fun ir(ms: Long)
    fun aleatorio()
    fun repetir()
    fun ponerDeSiguiente(canciones: List<Cancion>)
    fun alFinal(canciones: List<Cancion>)
    fun cola(): List<Pair<Int, String>>
    fun irACola(indice: Int)
    fun quitarDeCola(indice: Int)
    /** Apaga la música en esos minutos; con 0 minutos y [acabar], al final de esta canción; con 0 y false, quita el temporizador. */
    fun dormir(minutos: Int, acabar: Boolean)
}

class Modelo(app: Application) : AndroidViewModel(app), Mando {
    val memoria = Memoria.de(app)
    var coleccion by mutableStateOf<Coleccion?>(null); private set
    var recuerdos by mutableStateOf(Recuerdos()); private set
    var propuestas by mutableStateOf(Propuestas()); private set
    override var sonando by mutableStateOf(Sonando()); private set

    private val app: Application get() = getApplication()
    private val gustos = app.getSharedPreferences("gusto", Context.MODE_PRIVATE)
    var gusto by mutableStateOf(Gusto.deTexto(gustos.getString("gusto", null))); private set
    /** La foto recién escogida, mientras la pantalla la toma. */
    var fotoNueva by mutableStateOf<String?>(null)

    private var control: MediaController? = null
    private val futuro = MediaController.Builder(app, SessionToken(app, ComponentName(app, Servicio::class.java)))
        .setListener(object : MediaController.Listener { override fun onExtrasChanged(c: MediaController, extras: Bundle) = mirar() }).buildAsync()
    private var lectura: Job? = null

    init {
        futuro.addListener({
            control = runCatching { futuro.get() }.getOrNull()?.also { c ->
                c.addListener(object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) = mirar() })
            }
            mirar()
        }, MoreExecutors.directExecutor())
        viewModelScope.launch {
            memoria.version.collect {
                recuerdos = withContext(Dispatchers.IO) { Recuerdos(memoria.favoritas(), memoria.listas(), memoria.vetadas(), memoria.resumen()) }
            }
        }
    }

    fun leer() {
        if (lectura?.isActive == true) return
        lectura = viewModelScope.launch {
            coleccion = withContext(Dispatchers.IO) { leerBiblioteca(app).let { pasarLoAprendido(it); Coleccion(it, carpetasOcultas(app)) } }
            if (!ocupado) pendientes = withContext(Dispatchers.IO) { buscarPendientes() }
            mirar()
            proponer()
        }
    }

    /** Solo al abrir la app o si usted lo pide: que las sugerencias no salten mientras las mira. */
    private suspend fun proponer() {
        val todas = coleccion?.musica ?: return
        propuestas = withContext(Dispatchers.IO) { recomendador(getApplication(), memoria, todas).run { Propuestas(titulo(), paraAhora(), haceRato(), escuchadas) } }
    }

    fun vetar(c: Cancion, si: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { memoria.vetar(c.clave, si) }
            if (si) propuestas = propuestas.run { copy(ahora = ahora.filter { it.cancion.clave != c.clave }, haceRato = haceRato.filter { it.cancion.clave != c.clave }) } else proponer()
        }
    }

    fun guardarCopia(destino: Uri, listo: (String) -> Unit) {
        viewModelScope.launch {
            val bien = withContext(Dispatchers.IO) {
                runCatching { getApplication<Application>().contentResolver.openOutputStream(destino, "wt")!!.use { it.write(memoria.copiar().copy(gusto = gusto.aTexto(), foto = leerFoto(), sonido = sonido.aTexto(), ocultas = carpetasOcultas(app).toList()).aTexto().toByteArray()) } }.isSuccess
            }
            listo(if (bien) "Copia guardada" else "No se pudo guardar la copia. Pruebe en otra carpeta.")
        }
    }

    fun recuperarCopia(origen: Uri, listo: (String) -> Unit) {
        viewModelScope.launch {
            val copia = withContext(Dispatchers.IO) {
                runCatching { Copia.deTexto(getApplication<Application>().contentResolver.openInputStream(origen)!!.use { it.readBytes().decodeToString() }).also(memoria::recuperar) }.getOrNull()
            }
            copia?.gusto?.let { texto ->
                val g = Gusto.deTexto(texto)
                val foto = withContext(Dispatchers.IO) { copia.foto?.let { f -> traerFoto { Base64.decode(f, Base64.DEFAULT) } } }
                aplicar(g.copy(foto = foto.orEmpty(), fondo = if (foto == null && g.fondo == Fondo.FOTO) Fondo.LOBO else g.fondo))
            }
            copia?.sonido?.let { ajustarSonido(Sonido.deTexto(it)) }
            copia?.ocultas?.let { ocultarCarpetas(app, it.toSet()); leer() }
            if (copia != null) proponer()
            listo(copia?.let { "Copia recuperada: ${it.escuchas.size} registros de escucha" } ?: "Ese archivo no es una copia de Molina Music. No se cambió nada.")
        }
    }

    fun aplicar(g: Gusto) {
        gusto = g
        gustos.edit().putString("gusto", g.aTexto()).apply()
        viewModelScope.launch(Dispatchers.IO) { app.filesDir.listFiles { f -> f.name.startsWith(FOTO) && f.name != g.foto }?.forEach { it.delete() } }
    }

    fun escogerFoto(origen: Uri, avisar: (String) -> Unit) {
        viewModelScope.launch {
            fotoNueva = withContext(Dispatchers.IO) { traerFoto { app.contentResolver.openInputStream(origen)!!.use { it.readBytes() } } }
            if (fotoNueva == null) avisar("No pude abrir esa foto. Pruebe con otra.")
        }
    }

    /** Guarda una copia más liviana dentro de la app: así sigue aunque usted borre la foto de la galería. */
    private fun traerFoto(leer: () -> ByteArray): String? = runCatching {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(leer()))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val parte = 1600f / maxOf(info.size.width, info.size.height)
            if (parte < 1) d.setTargetSize((info.size.width * parte).toInt().coerceAtLeast(1), (info.size.height * parte).toInt().coerceAtLeast(1))
        }
        "$FOTO${System.currentTimeMillis()}.jpg".also { n -> File(app.filesDir, n).outputStream().use { check(b.compress(Bitmap.CompressFormat.JPEG, 85, it)) } }
    }.getOrNull()

    private fun leerFoto() = if (gusto.fondo == Fondo.FOTO) runCatching { Base64.encodeToString(File(app.filesDir, gusto.foto).readBytes(), Base64.NO_WRAP) }.getOrNull() else null

    var sonido by mutableStateOf(Mesa.run { cargar(app); sonido }); private set
    fun ajustarSonido(s: Sonido) { sonido = s; Mesa.poner(app, s) }

    fun ocultar(carpeta: String, si: Boolean) {
        ocultarCarpetas(app, carpetasOcultas(app).let { if (si) it + carpeta else it - carpeta })
        leer()
    }

    /** Hay un trabajo con archivos en marcha. */
    var ocupado by mutableStateOf(false); private set

    /** [pedir] muestra el permiso de Android para esos archivos y avisa si usted dijo que sí. */
    fun corregir(cambios: List<Pair<Cancion, Nombre>>, pedir: (PendingIntent, (Boolean) -> Unit) -> Unit, avisar: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || ocupado) return
        val lista = cambios.filter { it.first.id != sonando.cancion?.id }.take(300)
        if (lista.isEmpty()) { avisar("Esa está sonando. Ponga otra y vuelva a intentarlo."); return }
        pedir(MediaStore.createWriteRequest(app.contentResolver, lista.map { it.first.uri })) { si ->
            if (!si) return@pedir
            ocupado = true
            viewModelScope.launch {
                val hechas = withContext(Dispatchers.IO) { lista.filter { (c, n) -> escribir(c, n) }.map { it.first } }
                refrescar(hechas)
                pendientes = withContext(Dispatchers.IO) { buscarPendientes() }
                val faltan = lista.size - hechas.size
                avisar((if (hechas.size == 1) "1 canción corregida" else "${hechas.size} canciones corregidas") + if (faltan > 0) ". A $faltan no se les pudo cambiar el nombre." else "")
                ocupado = false
            }
        }
    }

    /**
     * Queda anotado cómo se llamaba antes de tocar el archivo: si la app se cierra o el teléfono se demora en leer
     * el nombre nuevo, lo aprendido se pasa la próxima vez.
     */
    private fun pasarLoAprendido(todas: List<Cancion>) {
        val p = app.getSharedPreferences("nombres", Context.MODE_PRIVATE)
        val antes = p.all
        if (antes.isEmpty()) return
        val listos = todas.mapNotNull { c -> (antes["${c.id}"] as? String)?.takeIf { it != c.clave }?.let { c to it } }
        if (listos.isEmpty()) return
        memoria.renombrar(listos.map { (c, vieja) -> vieja to c.clave })
        p.edit().apply { listos.forEach { remove("${it.first.id}") } }.commit()
    }

    private fun escribir(c: Cancion, n: Nombre): Boolean = runCatching {
        // Ni la que empezó a sonar entretanto, ni una que tenga su copia esperando a que la recuperen.
        if (c.id == sonando.cancion?.id || File(app.filesDir, "$RESPALDO${c.id}.mp3").exists()) return false
        app.getSharedPreferences("nombres", Context.MODE_PRIVATE).edit().putString("${c.id}", c.clave).commit()
        abrirParaCambiar(c.uri) { escribirNombre(it, n, File(app.filesDir, "$RESPALDO${c.id}.mp3")) }
    }.getOrDefault(false)

    private fun <T> abrirParaCambiar(u: Uri, que: (DosVias) -> T) = app.contentResolver.openFileDescriptor(u, "rw")!!.use { d -> que(DosVias(FileInputStream(d.fileDescriptor).channel, FileOutputStream(d.fileDescriptor).channel)) }

    /** Canciones que quedaron a medio cambiar porque el teléfono se apagó: id y copia completa. */
    var pendientes by mutableStateOf(emptyMap<Long, File>()); private set

    private fun buscarPendientes() = app.filesDir.listFiles { f -> f.name.startsWith(RESPALDO) && f.name.endsWith(".mp3") }.orEmpty().mapNotNull { f -> f.name.removePrefix(RESPALDO).removeSuffix(".mp3").toLongOrNull()?.let { it to f } }.toMap()

    fun rescatar(pedir: (PendingIntent, (Boolean) -> Unit) -> Unit, avisar: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || ocupado || pendientes.isEmpty()) return
        val lista = pendientes.map { (id, f) -> ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id) to f }
        pedir(MediaStore.createWriteRequest(app.contentResolver, lista.map { it.first })) { si ->
            if (!si) return@pedir
            ocupado = true
            viewModelScope.launch {
                val n = withContext(Dispatchers.IO) { lista.count { (u, f) -> runCatching { abrirParaCambiar(u) { devolver(it, f) }; f.delete() }.getOrDefault(false) } }
                pendientes = withContext(Dispatchers.IO) { buscarPendientes() }
                avisar(if (n == lista.size) "Listo: quedaron como estaban" else "No pude recuperar todas. Libere espacio y vuelva a intentarlo.")
                ocupado = false
            }
        }
    }

    /** Espera a que el teléfono lea los nombres nuevos y pasa lo aprendido de cada canción a su nombre nuevo. */
    private suspend fun refrescar(hechas: List<Cancion>) {
        if (hechas.isEmpty()) return
        val rutas = withContext(Dispatchers.IO) {
            hechas.mapNotNull { c -> app.contentResolver.query(c.uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { f -> if (f.moveToFirst()) f.getString(0) else null } }
        }
        withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { s ->
                val quedan = AtomicInteger(rutas.size)
                if (rutas.isEmpty()) s.resume(Unit) else MediaScannerConnection.scanFile(app, rutas.toTypedArray(), null) { _, _ -> if (quedan.decrementAndGet() == 0) s.resume(Unit) }
            }
        }
        val nuevas = withContext(Dispatchers.IO) {
            val todas = leerBiblioteca(app)
            val porId = todas.associateBy { it.id }
            pasarLoAprendido(todas)
            coleccion = Coleccion(todas, carpetasOcultas(app))
            porId
        }
        control?.run { val ids = hechas.associateBy { "${it.id}" }; for (i in 0 until mediaItemCount) getMediaItemAt(i).let { m -> if (m.mediaId in ids && i != currentMediaItemIndex) nuevas[m.mediaId.toLong()]?.let { replaceMediaItem(i, it.aItem(m.mezcla).conCruce()) } } }
        proponer()
    }

    /** A la papelera del teléfono: desde allí se pueden recuperar durante 30 días. Cada pareja es la que sobra y la que se queda. */
    fun aLaPapelera(sobran: List<Pair<Cancion, Cancion>>, pedir: (PendingIntent, (Boolean) -> Unit) -> Unit, avisar: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || ocupado) return
        val lista = sobran.filter { it.first.id != sonando.cancion?.id }
        if (lista.isEmpty()) { avisar("Esa está sonando. Ponga otra y vuelva a intentarlo."); return }
        pedir(MediaStore.createTrashRequest(app.contentResolver, lista.map { it.first.uri }, true)) { si ->
            if (!si) return@pedir
            viewModelScope.launch {
                withContext(Dispatchers.IO) { memoria.renombrar(lista.map { (a, b) -> a.clave to b.clave }) }
                control?.run { val ids = lista.map { "${it.first.id}" }.toSet(); for (i in mediaItemCount - 1 downTo 0) if (i != currentMediaItemIndex && getMediaItemAt(i).mediaId in ids) removeMediaItem(i) }
                avisar(if (lista.size == 1) "1 canción a la papelera" else "${lista.size} canciones a la papelera")
                lectura?.join(); leer()
            }
        }
    }

    private fun mirar() {
        val c = control ?: return
        sonando = Sonando(c.currentMediaItem?.let { coleccion?.id(it.mediaId) }, c.isPlaying, c.shuffleModeEnabled, c.repeatMode, c.sessionExtras.getLong("dormir"))
    }

    fun editar(accion: Memoria.() -> Unit) { viewModelScope.launch(Dispatchers.IO) { memoria.accion() } }

    override val posicion get() = control?.currentPosition ?: 0L

    override fun tocar(canciones: List<Cancion>, desde: Int, mezcla: Boolean) {
        val c = control ?: return
        if (mezcla) { c.shuffleModeEnabled = false; c.repeatMode = Player.REPEAT_MODE_OFF } // la mezcla ya trae su orden
        c.setMediaItems(canciones.map { it.aItem(mezcla) }, desde, 0)
        c.prepare()
        c.play()
    }

    override fun mezclar(canciones: List<Cancion>) {
        if (canciones.isEmpty()) return
        control?.shuffleModeEnabled = true
        // Que no arranque con algo que acaba de oír.
        val recientes = recuerdos.resumen.recientes.take(minOf(20, canciones.size / 2)).toSet()
        tocar(canciones, canciones.indices.filter { canciones[it].clave !in recientes }.ifEmpty { canciones.indices.toList() }.random())
    }

    override fun miMezcla() {
        val todas = coleccion?.musica ?: return
        viewModelScope.launch {
            val m = withContext(Dispatchers.IO) { recomendador(getApplication(), memoria, todas).mezcla(20) }
            if (m.isNotEmpty()) tocar(m.map { it.cancion }, 0, mezcla = true)
        }
    }

    override fun alternar() {
        val c = control ?: return
        if (c.isPlaying) { c.pause(); return }
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
        c.play()
    }

    override fun siguiente() { control?.run { seekToNext(); play() } }
    override fun anterior() { control?.run { seekToPrevious(); play() } }
    override fun ir(ms: Long) { control?.seekTo(ms) }
    override fun aleatorio() { control?.run { shuffleModeEnabled = !shuffleModeEnabled } }
    override fun repetir() {
        control?.run {
            repeatMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    override fun ponerDeSiguiente(canciones: List<Cancion>) {
        val p = control ?: return
        if (p.mediaItemCount == 0) tocar(canciones, 0) else p.addMediaItems(p.currentMediaItemIndex + 1, canciones.map { it.aItem() })
    }

    override fun alFinal(canciones: List<Cancion>) {
        val p = control ?: return
        if (p.mediaItemCount == 0) tocar(canciones, 0) else p.addMediaItems(canciones.map { it.aItem() })
    }

    override fun dormir(minutos: Int, acabar: Boolean) {
        control?.sendCustomCommand(SessionCommand(DORMIR, Bundle.EMPTY), Bundle().apply { putInt("minutos", minutos); putBoolean("acabar", acabar) })
    }

    /** Lo que sigue, en el orden real (también en aleatorio). Cada pareja es puesto en la cola e id. */
    override fun cola(): List<Pair<Int, String>> {
        val c = control ?: return emptyList()
        val t = c.currentTimeline
        if (t.isEmpty) return emptyList()
        val v = Timeline.Window()
        val repite = if (c.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        return buildList {
            var i = t.getNextWindowIndex(c.currentMediaItemIndex, repite, c.shuffleModeEnabled)
            while (i != C.INDEX_UNSET && i != c.currentMediaItemIndex && size < 100) {
                add(i to t.getWindow(i, v).mediaItem.mediaId)
                i = t.getNextWindowIndex(i, repite, c.shuffleModeEnabled)
            }
        }
    }

    override fun irACola(indice: Int) { control?.run { seekTo(indice, 0); play() } }
    override fun quitarDeCola(indice: Int) { control?.removeMediaItem(indice) }

    override fun onCleared() = MediaController.releaseFuture(futuro)
}
