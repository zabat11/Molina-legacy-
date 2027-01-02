package co.molinalegacy.musica

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Orden(val nombre: String) { TITULO("Por título"), ARTISTA("Por artista"), RECIENTES("Agregadas hace poco") }

/** La música del teléfono ya organizada. */
class Coleccion(todas: List<Cancion>) {
    val musica = todas.filter { !it.voz }.sortedBy { sinTildes(it.titulo) }
    val voces = todas.filter { it.voz }.sortedByDescending { it.agregada }
    val nuevas = musica.sortedByDescending { it.agregada }.take(100)
    val artistas = grupos(musica) { it.artista }
    val albumes = grupos(musica.sortedBy { it.pista }) { it.album }
    val carpetas = grupos(musica) { it.carpeta }
    val generos = grupos(musica) { it.genero }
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
    fun ponerDeSiguiente(c: Cancion)
    fun alFinal(c: Cancion)
    fun cola(): List<Pair<Int, String>>
    fun irACola(indice: Int)
    fun quitarDeCola(indice: Int)
}

class Modelo(app: Application) : AndroidViewModel(app), Mando {
    val memoria = Memoria.de(app)
    var coleccion by mutableStateOf<Coleccion?>(null); private set
    var recuerdos by mutableStateOf(Recuerdos()); private set
    var propuestas by mutableStateOf(Propuestas()); private set
    override var sonando by mutableStateOf(Sonando()); private set

    private var control: MediaController? = null
    private val futuro = MediaController.Builder(app, SessionToken(app, ComponentName(app, Servicio::class.java))).buildAsync()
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
            coleccion = withContext(Dispatchers.IO) { Coleccion(leerBiblioteca(getApplication<Application>() as Context)) }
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
                runCatching { getApplication<Application>().contentResolver.openOutputStream(destino, "wt")!!.use { it.write(memoria.copiar().aTexto().toByteArray()) } }.isSuccess
            }
            listo(if (bien) "Copia guardada" else "No se pudo guardar la copia. Pruebe en otra carpeta.")
        }
    }

    fun recuperarCopia(origen: Uri, listo: (String) -> Unit) {
        viewModelScope.launch {
            val copia = withContext(Dispatchers.IO) {
                runCatching { Copia.deTexto(getApplication<Application>().contentResolver.openInputStream(origen)!!.use { it.readBytes().decodeToString() }).also(memoria::recuperar) }.getOrNull()
            }
            if (copia != null) proponer()
            listo(copia?.let { "Copia recuperada: ${it.escuchas.size} registros de escucha" } ?: "Ese archivo no es una copia de Molina Music. No se cambió nada.")
        }
    }

    private fun mirar() {
        val c = control ?: return
        sonando = Sonando(c.currentMediaItem?.let { coleccion?.id(it.mediaId) }, c.isPlaying, c.shuffleModeEnabled, c.repeatMode)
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

    override fun ponerDeSiguiente(c: Cancion) {
        val p = control ?: return
        if (p.mediaItemCount == 0) tocar(listOf(c), 0) else p.addMediaItem(p.currentMediaItemIndex + 1, c.aItem())
    }

    override fun alFinal(c: Cancion) {
        val p = control ?: return
        if (p.mediaItemCount == 0) tocar(listOf(c), 0) else p.addMediaItem(c.aItem())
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
