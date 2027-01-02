package co.molinalegacy.musica

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

internal enum class Tipo(val nombre: String) {
    INICIO("Molina Music"), CANCIONES("Canciones"), ALBUMES("Álbumes"), ARTISTAS("Artistas"), CARPETAS("Carpetas"), GENEROS("Géneros"), MEMORIA("Mi memoria"),
    BUSCAR("Buscar"), ALBUM(""), ARTISTA(""), CARPETA(""), GENERO(""), LISTA(""),
    FAVORITAS("Favoritas"), NUEVAS("Añadidas recientemente"), RECIENTES("Reproducidas recientemente"), MAS("Más reproducidas"), VOCES("Audios de voz"), HACE_RATO("Hace rato no la oye"), VETADAS("No sugeridas"), A_MI_MANERA("A mi manera"),
    SONIDO("Sonido"), ORDENAR("Ordenar mi música"), NOMBRES("Nombres por corregir"), REPETIDAS("Canciones repetidas"), OCULTAR("Carpetas ocultas"),
}

internal data class Lugar(val tipo: Tipo, val cual: String = "")

private val guardaRuta = listSaver<List<Lugar>, String>({ r -> r.flatMap { listOf(it.tipo.name, it.cual) } }, { l -> l.chunked(2).map { Lugar(Tipo.valueOf(it[0]), it[1]) } })

typealias Editar = (Memoria.() -> Unit) -> Unit

@Composable
fun PedirPermiso(pedir: () -> Unit) = Box(Modifier.fillMaxSize().background(Negro).safeDrawingPadding().padding(32.dp), Alignment.Center) {
    Column(Modifier.widthIn(max = 420.dp), Arrangement.spacedBy(Medida.grande), Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.lobo), null, Modifier.weight(1f, false).sizeIn(maxWidth = 260.dp, maxHeight = 260.dp))
        Text("Déjeme ver su música", color = Blanco, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium)
        Text("Android le va a preguntar si Molina Music puede abrir los audios del teléfono. La app no usa internet: nada sale de su celular.", color = Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        BotonFuerte("Dar permiso", Modifier.padding(top = 8.dp).fillMaxWidth(), alTocar = pedir)
    }
}

@Composable
fun Pantallas(
    col: Coleccion?, rec: Recuerdos, mando: Mando, editar: Editar, prop: Propuestas = Propuestas(),
    vetar: (Cancion, Boolean) -> Unit = { _, _ -> }, guardarCopia: () -> Unit = {}, recuperarCopia: () -> Unit = {}, ajustes: Ajustes = Ajustes(),
) {
    var ruta by rememberSaveable(stateSaver = guardaRuta) { mutableStateOf(listOf(Lugar(Tipo.INICIO))) }
    var grande by rememberSaveable { mutableStateOf(false) }
    var verCola by rememberSaveable { mutableStateOf(false) }
    var opciones by remember { mutableStateOf<Pair<Cancion, Long?>?>(null) }
    var dormir by rememberSaveable { mutableStateOf(false) }
    var corregir by remember { mutableStateOf<Cancion?>(null) }
    val avisos = remember { SnackbarHostState() }
    val alcance = rememberCoroutineScope()
    val avisar: (String) -> Unit = { alcance.launch { avisos.currentSnackbarData?.dismiss(); avisos.showSnackbar(it) } }
    // Cada pantalla se acuerda de por dónde iba: al volver, la lista sigue donde usted la dejó.
    val recuerda = rememberSaveableStateHolder()
    fun llave(r: List<Lugar>) = "${r.size} ${r.last()}"
    val abrir: (Lugar) -> Unit = { l -> (ruta + l).let { recuerda.removeState(llave(it)); ruta = it } }
    val cambiar: (Lugar) -> Unit = { l -> ruta = ruta.dropLast(1) + l }
    val volver = { ruta = ruta.dropLast(1).ifEmpty { ruta } }
    BackHandler(ruta.size > 1 && !grande) { volver() }
    BackHandler(grande) { grande = false }
    val favoritas = remember(rec) { rec.favoritas.toSet() }
    val corazon: (Cancion) -> Unit = { c -> val si = c.clave !in favoritas; editar { marcarFavorita(c.clave, si) } }

    Box(Modifier.fillMaxSize().background(Negro)) {
        FondoApp(mando.sonando.cancion, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                if (col == null) Cargando("Buscando su música…", Modifier.align(Alignment.Center))
                else AnimatedContent(
                    ruta, Modifier.fillMaxSize(), contentKey = ::llave, label = "pantalla",
                    transitionSpec = {
                        val hacia = if (targetState.size > initialState.size) 1 else if (targetState.size < initialState.size) -1 else 0
                        (fadeIn(tween(200, 60)) + slideInHorizontally(tween(260)) { hacia * it / 14 }) togetherWith fadeOut(tween(110)) using null
                    },
                ) { r ->
                    recuerda.SaveableStateProvider(llave(r)) {
                        Contenido(r.last(), col, rec, prop, mando, editar, guardarCopia, recuperarCopia, ajustes, { dormir = true }, abrir, cambiar, volver, avisar) { c, lista -> opciones = c to lista }
                    }
                }
                SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter)) { Snackbar(it, shape = Forma.portadaGrande, containerColor = SuperficieAlta, contentColor = Blanco) }
            }
            mando.sonando.cancion?.let { MiniReproductor(it, mando, { grande = true }) { verCola = true } } ?: Spacer(Modifier.navigationBarsPadding())
        }
        AnimatedVisibility(grande && mando.sonando.cancion != null, enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)), exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(260))) {
            mando.sonando.cancion?.let { c -> ReproductorGrande(c, c.clave in favoritas, mando, { grande = false }, { verCola = true }, { corazon(c) }, { opciones = c to null }, ajustes.aplicar, { grande = false; if (ruta.last().tipo != Tipo.SONIDO) abrir(Lugar(Tipo.SONIDO)) }) { dormir = true } }
        }
    }
    corregir?.let { c -> CorregirNombre(c, { corregir = null }) { ajustes.taller.corregir(listOf(c to it)) } }
    if (dormir) HojaDormir(mando, avisar) { dormir = false }
    if (verCola && col != null) HojaCola(col, mando) { verCola = false }
    opciones?.let { (c, lista) ->
        HojaOpciones(c, lista, c.clave in favoritas, c.clave in rec.vetadas, rec.listas, mando, editar, { corazon(c) }, { vetar(c, it) }, avisar, if (ajustes.taller.puede && c.mp3) ({ corregir = c }) else null, {
            grande = false; abrir(Lugar(Tipo.ARTISTA, c.artista))
        }) { opciones = null }
    }
}

@Composable
private fun Contenido(lugar: Lugar, col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, guardarCopia: () -> Unit, recuperarCopia: () -> Unit, ajustes: Ajustes, dormir: () -> Unit, abrir: (Lugar) -> Unit, cambiar: (Lugar) -> Unit, volver: () -> Unit, avisar: (String) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    fun grupo(g: List<Pair<String, List<Cancion>>>) = g.firstOrNull { it.first == lugar.cual }?.second.orEmpty()
    val varias = Varias(rec.listas, editar, avisar)
    /** Una lista con su portada; las automáticas llevan su nombre de siempre. */
    @Composable fun lista(canciones: List<Cancion>, icono: ImageVector, titulo: String = lugar.tipo.nombre, redonda: Boolean = false, vacio: String = "No hay canciones aquí.", detalle: (Cancion) -> String = { it.artista }) =
        ListaCanciones(titulo, canciones, mando, volver, opciones, Cabeza(icono, redonda), varias = varias, vacio = vacio, detalle = detalle)
    when (lugar.tipo) {
        Tipo.INICIO -> Inicio(col, rec, prop, mando, editar, dormir, abrir, opciones)
        Tipo.A_MI_MANERA -> AMiManera(ajustes, mando.sonando.cancion ?: prop.ahora.firstOrNull()?.cancion ?: col.musica.firstOrNull(), avisar, volver)
        Tipo.BUSCAR -> Buscar(col, mando, volver, opciones)
        Tipo.MEMORIA -> MiMemoria(col, rec, mando, volver, opciones, { abrir(Lugar(Tipo.VETADAS)) }, guardarCopia, recuperarCopia)
        Tipo.SONIDO -> PantallaSonido(ajustes.sonido, ajustes.ponerSonido, volver)
        Tipo.ORDENAR -> PantallaOrdenar(col, ajustes.taller, volver, { abrir(Lugar(Tipo.NOMBRES)) }, { abrir(Lugar(Tipo.REPETIDAS)) }) { abrir(Lugar(Tipo.OCULTAR)) }
        Tipo.NOMBRES -> PantallaNombres(col, ajustes.taller, volver)
        Tipo.REPETIDAS -> PantallaRepetidas(col, ajustes.taller, volver)
        Tipo.OCULTAR -> PantallaOcultar(col, ajustes.taller, volver)
        Tipo.ALBUMES -> Grupos(lugar.tipo, col.albumes, volver, cambiar) { abrir(Lugar(Tipo.ALBUM, it)) }
        Tipo.ARTISTAS -> Grupos(lugar.tipo, col.artistas, volver, cambiar) { abrir(Lugar(Tipo.ARTISTA, it)) }
        Tipo.CARPETAS -> Grupos(lugar.tipo, col.carpetas, volver, cambiar) { abrir(Lugar(Tipo.CARPETA, it)) }
        Tipo.GENEROS -> Grupos(lugar.tipo, col.generos, volver, cambiar) { abrir(Lugar(Tipo.GENERO, it)) }
        Tipo.CANCIONES -> ListaCanciones("Biblioteca", col.musica, mando, volver, opciones, varias = varias, ordenable = true, buscar = { abrir(Lugar(Tipo.BUSCAR)) }, encima = { Pestanas(lugar.tipo, cambiar) }, vacio = "No encontré música en el teléfono. Pase sus MP3 a la carpeta Music y vuelva a abrir la app.")
        Tipo.ALBUM -> lista(grupo(col.albumes), Icons.Rounded.Album, lugar.cual)
        Tipo.ARTISTA -> lista(grupo(col.artistas), Icons.Rounded.Person, lugar.cual, redonda = true)
        Tipo.CARPETA -> lista(grupo(col.carpetas), Icons.Rounded.Folder, nombreCarpeta(lugar.cual))
        Tipo.GENERO -> lista(grupo(col.generos), Icons.Rounded.LibraryMusic, lugar.cual)
        Tipo.VOCES -> ListaCanciones(lugar.tipo.nombre, col.voces, mando, volver, { _, _ -> }, mezcla = false)
        Tipo.FAVORITAS -> lista(remember(col, rec) { col.de(rec.favoritas) }, Icons.Rounded.FavoriteBorder, vacio = "Toque el corazón de una canción y aparecerá aquí.")
        Tipo.NUEVAS -> lista(col.nuevas, Icons.Rounded.MoreTime)
        Tipo.RECIENTES -> lista(remember(col, rec) { col.de(rec.resumen.recientes) }, Icons.Rounded.History, vacio = "Aquí quedará lo último que escuche.")
        Tipo.MAS -> lista(remember(col, rec) { col.de(rec.resumen.masEscuchadas.map { it.first }) }, Icons.Rounded.Star, vacio = "Escuche música y aquí verá sus favoritas de verdad.")
        Tipo.HACE_RATO -> {
            val porque = remember(prop) { prop.haceRato.associate { it.cancion.id to it.porque } }
            lista(prop.haceRato.map { it.cancion }, Icons.Rounded.HourglassEmpty, detalle = { porque[it.id].orEmpty() }, vacio = "Aquí saldrán las que le gustan y lleva dos semanas o más sin poner. Apenas nos estamos conociendo.")
        }
        Tipo.VETADAS -> lista(remember(col, rec) { col.de(rec.vetadas) }, Icons.Rounded.Block, vacio = "No hay canciones por fuera de las sugerencias.")
        Tipo.LISTA -> {
            val l = rec.listas.firstOrNull { "${it.id}" == lugar.cual }
            var renombrar by remember { mutableStateOf(false) }
            var borrar by remember { mutableStateOf(false) }
            ListaCanciones(
                l?.nombre.orEmpty(), remember(col, l) { col.de(l?.claves.orEmpty()) }, mando, volver, { c, _ -> opciones(c, l?.id) }, Cabeza(Icons.Rounded.LibraryMusic), varias = Varias(rec.listas, editar, avisar, l?.id),
                vacio = "Lista vacía. En cualquier canción toque ⋮ y luego «Agregar a una lista».",
            ) { cerrar ->
                EnMenu("Cambiar nombre", Icons.Rounded.Edit) { cerrar(); renombrar = true }
                EnMenu("Borrar lista", Icons.Rounded.DeleteOutline) { cerrar(); borrar = true }
            }
            if (l != null && renombrar) PedirNombre("Cambiar nombre", l.nombre, { renombrar = false }) { n -> editar { renombrarLista(l.id, n) } }
            if (l != null && borrar) Dialogo("¿Borrar «${l.nombre}»?", "Borrar", { borrar = false; volver(); editar { borrarLista(l.id) }; avisar("Lista borrada") }, { borrar = false }, "Las canciones siguen en su teléfono.")
        }
    }
}

fun nombreCarpeta(ruta: String) = ruta.substringAfterLast('/').ifEmpty { "Memoria del teléfono" }

fun icono(p: Pieza): ImageVector = when (p) {
    Pieza.CANCIONES -> Icons.Rounded.MusicNote
    Pieza.ALBUMES -> Icons.Rounded.Album
    Pieza.ARTISTAS -> Icons.Rounded.Person
    Pieza.CARPETAS -> Icons.Rounded.Folder
    Pieza.GENEROS -> Icons.Rounded.LibraryMusic
    Pieza.MEMORIA -> Icons.Rounded.Insights
    Pieza.FAVORITAS -> Icons.Rounded.FavoriteBorder
    Pieza.HACE_RATO -> Icons.Rounded.HourglassEmpty
    Pieza.NUEVAS -> Icons.Rounded.MoreTime
    Pieza.RECIENTES -> Icons.Rounded.History
    Pieza.MAS -> Icons.Rounded.Star
    Pieza.PARA_USTED -> Icons.Rounded.AutoAwesome
    Pieza.CUADRICULA -> Icons.Rounded.GridView
    Pieza.LISTAS -> Icons.AutoMirrored.Rounded.QueueMusic
    Pieza.CORAZON -> Icons.Rounded.Favorite
    Pieza.EFECTOS -> Icons.Rounded.GraphicEq
    Pieza.SALTOS -> Icons.Rounded.Forward10
    Pieza.DORMIR -> Icons.Rounded.Bedtime
    Pieza.ALEATORIO -> Icons.Rounded.Shuffle
    Pieza.REPETIR -> Icons.Rounded.Repeat
}

@Composable
fun PedirNombre(titulo: String, inicial: String, cerrar: () -> Unit, listo: (String) -> Unit) {
    var n by rememberSaveable { mutableStateOf(inicial) }
    val aceptar = { if (n.isNotBlank()) { listo(n); cerrar() } }
    Dialogo(titulo, "Guardar", aceptar, cerrar, puede = n.isNotBlank()) { Campo("Nombre", n, Modifier.fillMaxWidth(), alAceptar = aceptar) { n = it.take(60) } }
}
