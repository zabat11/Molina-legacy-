package co.molinalegacy.musica

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private enum class Tipo(val nombre: String) {
    INICIO("Molina Music"), CANCIONES("Canciones"), ALBUMES("Álbumes"), ARTISTAS("Artistas"), CARPETAS("Carpetas"), GENEROS("Géneros"), MEMORIA("Mi memoria"),
    BUSCAR("Buscar"), ALBUM(""), ARTISTA(""), CARPETA(""), GENERO(""), LISTA(""),
    FAVORITAS("Favoritas"), NUEVAS("Añadidas recientemente"), RECIENTES("Reproducidas recientemente"), MAS("Más reproducidas"), VOCES("Audios de voz"), HACE_RATO("Hace rato no la oye"), VETADAS("No sugeridas"),
}

private data class Lugar(val tipo: Tipo, val cual: String = "")

private val guardaRuta = listSaver<List<Lugar>, String>({ r -> r.flatMap { listOf(it.tipo.name, it.cual) } }, { l -> l.chunked(2).map { Lugar(Tipo.valueOf(it[0]), it[1]) } })

typealias Editar = (Memoria.() -> Unit) -> Unit

@Composable
fun PedirPermiso(pedir: () -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(32.dp), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Image(painterResource(R.drawable.lobo), null, Modifier.size(260.dp))
        Text("Déjeme ver su música", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text("Android le va a preguntar si Molina Music puede abrir los audios del teléfono. La app no usa internet: nada sale de su celular.", color = Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Button(pedir) { Text("Dar permiso") }
    }
}

@Composable
fun Pantallas(
    col: Coleccion?, rec: Recuerdos, mando: Mando, editar: Editar, prop: Propuestas = Propuestas(),
    vetar: (Cancion, Boolean) -> Unit = { _, _ -> }, guardarCopia: () -> Unit = {}, recuperarCopia: () -> Unit = {},
) {
    var ruta by rememberSaveable(stateSaver = guardaRuta) { mutableStateOf(listOf(Lugar(Tipo.INICIO))) }
    var grande by rememberSaveable { mutableStateOf(false) }
    var verCola by rememberSaveable { mutableStateOf(false) }
    var opciones by remember { mutableStateOf<Pair<Cancion, Long?>?>(null) }
    val avisos = remember { SnackbarHostState() }
    val alcance = rememberCoroutineScope()
    val avisar: (String) -> Unit = { alcance.launch { avisos.currentSnackbarData?.dismiss(); avisos.showSnackbar(it) } }
    val volver = { ruta = ruta.dropLast(1) }
    BackHandler(ruta.size > 1 && !grande) { volver() }
    BackHandler(grande) { grande = false }
    val favoritas = remember(rec) { rec.favoritas.toSet() }
    val corazon: (Cancion) -> Unit = { c -> val si = c.clave !in favoritas; editar { marcarFavorita(c.clave, si) } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                Image(painterResource(R.drawable.lobo), null, Modifier.align(Alignment.Center).fillMaxWidth(.72f).widthIn(max = 420.dp), alpha = .55f) // tenue para que se lea la lista
                if (col == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else Contenido(ruta.last(), col, rec, prop, mando, editar, guardarCopia, recuperarCopia, { ruta = ruta + it }, volver, avisar) { c, lista -> opciones = c to lista }
                SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter)) { Snackbar(it, containerColor = Color(0xFF25232C), contentColor = Color.White) }
            }
            mando.sonando.cancion?.let { MiniReproductor(it, mando, { grande = true }) { verCola = true } } ?: Spacer(Modifier.navigationBarsPadding())
        }
        AnimatedVisibility(grande && mando.sonando.cancion != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            mando.sonando.cancion?.let { c -> ReproductorGrande(c, c.clave in favoritas, mando, { grande = false }, { verCola = true }, { corazon(c) }, { opciones = c to null }) }
        }
    }
    if (verCola && col != null) HojaCola(col, mando) { verCola = false }
    opciones?.let { (c, lista) ->
        HojaOpciones(c, lista, c.clave in favoritas, c.clave in rec.vetadas, rec.listas, mando, editar, { corazon(c) }, { vetar(c, it) }, avisar, {
            grande = false; ruta = ruta + Lugar(Tipo.ARTISTA, c.artista)
        }) { opciones = null }
    }
}

@Composable
private fun Contenido(lugar: Lugar, col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, guardarCopia: () -> Unit, recuperarCopia: () -> Unit, abrir: (Lugar) -> Unit, volver: () -> Unit, avisar: (String) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    fun grupo(g: List<Pair<String, List<Cancion>>>) = g.firstOrNull { it.first == lugar.cual }?.second.orEmpty()
    key(lugar) {
        when (lugar.tipo) {
            Tipo.INICIO -> Inicio(col, rec, prop, mando, editar, abrir, opciones)
            Tipo.BUSCAR -> Buscar(col, mando, volver, opciones)
            Tipo.MEMORIA -> MiMemoria(col, rec, mando, volver, opciones, { abrir(Lugar(Tipo.VETADAS)) }, guardarCopia, recuperarCopia)
            Tipo.ALBUMES -> Grupos(lugar, col.albumes, Icons.Filled.Album, volver) { abrir(Lugar(Tipo.ALBUM, it)) }
            Tipo.ARTISTAS -> Grupos(lugar, col.artistas, Icons.Filled.Person, volver) { abrir(Lugar(Tipo.ARTISTA, it)) }
            Tipo.CARPETAS -> Grupos(lugar, col.carpetas, Icons.Filled.Folder, volver) { abrir(Lugar(Tipo.CARPETA, it)) }
            Tipo.GENEROS -> Grupos(lugar, col.generos, Icons.Filled.LibraryMusic, volver) { abrir(Lugar(Tipo.GENERO, it)) }
            Tipo.CANCIONES -> ListaCanciones("Canciones", col.musica, mando, volver, opciones, ordenable = true, buscar = { abrir(Lugar(Tipo.BUSCAR)) }, vacio = "No encontré música en el teléfono. Pase sus MP3 a la carpeta Music y vuelva a abrir la app.")
            Tipo.ALBUM -> ListaCanciones(lugar.cual, grupo(col.albumes), mando, volver, opciones)
            Tipo.ARTISTA -> ListaCanciones(lugar.cual, grupo(col.artistas), mando, volver, opciones)
            Tipo.CARPETA -> ListaCanciones(nombreCarpeta(lugar.cual), grupo(col.carpetas), mando, volver, opciones)
            Tipo.GENERO -> ListaCanciones(lugar.cual, grupo(col.generos), mando, volver, opciones)
            Tipo.VOCES -> ListaCanciones(lugar.tipo.nombre, col.voces, mando, volver, { _, _ -> }, mezcla = false)
            Tipo.FAVORITAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.favoritas) }, mando, volver, opciones, vacio = "Toque el corazón de una canción y aparecerá aquí.")
            Tipo.NUEVAS -> ListaCanciones(lugar.tipo.nombre, col.nuevas, mando, volver, opciones)
            Tipo.RECIENTES -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.resumen.recientes) }, mando, volver, opciones, vacio = "Aquí quedará lo último que escuche.")
            Tipo.MAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.resumen.masEscuchadas.map { it.first }) }, mando, volver, opciones, vacio = "Escuche música y aquí verá sus favoritas de verdad.")
            Tipo.HACE_RATO -> {
                val porque = remember(prop) { prop.haceRato.associate { it.cancion.id to it.porque } }
                ListaCanciones(lugar.tipo.nombre, prop.haceRato.map { it.cancion }, mando, volver, opciones, detalle = { porque[it.id].orEmpty() }, vacio = "Aquí saldrán las que le gustan y lleva dos semanas o más sin poner. Apenas nos estamos conociendo.")
            }
            Tipo.VETADAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.vetadas) }, mando, volver, opciones, vacio = "No hay canciones por fuera de las sugerencias.")
            Tipo.LISTA -> {
                val l = rec.listas.firstOrNull { "${it.id}" == lugar.cual }
                var renombrar by remember { mutableStateOf(false) }
                var borrar by remember { mutableStateOf(false) }
                ListaCanciones(l?.nombre.orEmpty(), remember(col, l) { col.de(l?.claves.orEmpty()) }, mando, volver, { c, _ -> opciones(c, l?.id) }, vacio = "Lista vacía. En cualquier canción toque ⋮ y luego «Agregar a una lista».") { cerrar ->
                    DropdownMenuItem({ Text("Cambiar nombre") }, { cerrar(); renombrar = true })
                    DropdownMenuItem({ Text("Borrar lista") }, { cerrar(); borrar = true })
                }
                if (l != null && renombrar) PedirNombre("Cambiar nombre", l.nombre, { renombrar = false }) { n -> editar { renombrarLista(l.id, n) } }
                if (l != null && borrar) AlertDialog(
                    { borrar = false }, title = { Text("¿Borrar «${l.nombre}»?") }, text = { Text("Las canciones siguen en su teléfono.") },
                    confirmButton = { TextButton({ borrar = false; volver(); editar { borrarLista(l.id) }; avisar("Lista borrada") }) { Text("Borrar", color = VioletaClaro) } },
                    dismissButton = { TextButton({ borrar = false }) { Text("Cancelar", color = Gris) } },
                )
            }
        }
    }
}

private fun nombreCarpeta(ruta: String) = ruta.substringAfterLast('/').ifEmpty { "Memoria del teléfono" }

@Composable
fun Barra(titulo: String, volver: (() -> Unit)? = null, acciones: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (volver != null) Boton(Icons.AutoMirrored.Filled.ArrowBack, "Volver", volver) else Spacer(Modifier.width(16.dp))
        Text(titulo, Modifier.weight(1f).padding(horizontal = 8.dp), Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        acciones()
    }

@Composable
fun Boton(icono: ImageVector, que: String, color: Color = Color.White, tam: Int = 24, alTocar: () -> Unit) =
    IconButton(alTocar, Modifier.size(maxOf(48, tam + 16).dp)) { Icon(icono, que, Modifier.size(tam.dp), color) }

@Composable
fun Boton(icono: ImageVector, que: String, alTocar: () -> Unit) = Boton(icono, que, Color.White, 24, alTocar)

@Composable
private fun Mezclar(modifier: Modifier, canciones: List<Cancion>, mando: Mando) = FloatingActionButton(
    { mando.mezclar(canciones) }, modifier.padding(16.dp), shape = androidx.compose.foundation.shape.CircleShape, containerColor = Violeta, contentColor = Color.White,
) { Icon(Icons.Filled.Shuffle, "Mezclar todo") }

@Composable
private fun Inicio(col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, abrir: (Lugar) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    var crear by remember { mutableStateOf(false) }
    val cuadros = listOf(
        Triple(Tipo.CANCIONES, Icons.Filled.MusicNote, col.musica.size), Triple(Tipo.ALBUMES, Icons.Filled.Album, col.albumes.size), Triple(Tipo.ARTISTAS, Icons.Filled.Person, col.artistas.size),
        Triple(Tipo.CARPETAS, Icons.Filled.Folder, col.carpetas.size), Triple(Tipo.GENEROS, Icons.Filled.LibraryMusic, col.generos.size), Triple(Tipo.MEMORIA, Icons.Filled.Insights, rec.resumen.escuchas),
    )
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
            item { Barra("Molina Music") { Boton(Icons.Filled.Search, "Buscar") { abrir(Lugar(Tipo.BUSCAR)) } } }
            if (prop.ahora.isNotEmpty()) item { ParaUsted(prop, mando) { opciones(it, null) } }
            items(2) { fila ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    cuadros.drop(fila * 3).take(3).forEach { (tipo, icono, n) ->
                        Column(Modifier.weight(1f).clickable { abrir(Lugar(tipo)) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icono, null, Modifier.size(38.dp), Violeta)
                            Text(tipo.nombre, Modifier.padding(top = 8.dp), Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text(if (tipo == Tipo.MEMORIA) (if (n == 1) "1 escucha" else "$n escuchas") else "$n", color = Gris, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Listas", Modifier.weight(1f), Color.White, style = MaterialTheme.typography.titleLarge)
                    Boton(Icons.Filled.Add, "Crear lista") { crear = true }
                }
            }
            item { Renglon(Icons.Outlined.FavoriteBorder, "Favoritas", cuantas(col.de(rec.favoritas).size)) { abrir(Lugar(Tipo.FAVORITAS)) } }
            item { Renglon(Icons.Outlined.HourglassEmpty, "Hace rato no la oye", cuantas(prop.haceRato.size)) { abrir(Lugar(Tipo.HACE_RATO)) } }
            item { Renglon(Icons.Outlined.MoreTime, "Añadidas recientemente", cuantas(col.nuevas.size)) { abrir(Lugar(Tipo.NUEVAS)) } }
            item { Renglon(Icons.Outlined.History, "Reproducidas recientemente", cuantas(col.de(rec.resumen.recientes).size)) { abrir(Lugar(Tipo.RECIENTES)) } }
            item { Renglon(Icons.Outlined.Star, "Más reproducidas", cuantas(col.de(rec.resumen.masEscuchadas.map { it.first }).size)) { abrir(Lugar(Tipo.MAS)) } }
            itemsIndexed(rec.listas, { _, l -> l.id }) { _, l -> Renglon(Icons.AutoMirrored.Filled.QueueMusic, l.nombre, cuantas(col.de(l.claves).size)) { abrir(Lugar(Tipo.LISTA, "${l.id}")) } }
            if (col.voces.isNotEmpty()) item { Renglon(Icons.Outlined.Mic, "Audios de voz", "${col.voces.size} de ElevenLabs, aparte de su música") { abrir(Lugar(Tipo.VOCES)) } }
        }
        if (col.musica.isNotEmpty()) Mezclar(Modifier.align(Alignment.BottomEnd), col.musica, mando)
    }
    if (crear) PedirNombre("Nueva lista", "", { crear = false }) { n -> editar { crearLista(n) } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ParaUsted(prop: Propuestas, mando: Mando, opciones: (Cancion) -> Unit) = Column(Modifier.padding(bottom = 12.dp)) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Para usted ahora", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text(if (prop.escuchadas < 20) "Apenas lo estoy conociendo: cada canción me enseña" else prop.momento, color = Gris, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
        }
        Button({ mando.miMezcla() }, Modifier.padding(start = 12.dp), contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) {
            Icon(Icons.Filled.AllInclusive, null, Modifier.size(20.dp))
            Text("Mi mezcla", Modifier.padding(start = 8.dp))
        }
    }
    LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(prop.ahora, { _, s -> s.cancion.id }) { i, s ->
            val suena = s.cancion.id == mando.sonando.cancion?.id
            Column(
                Modifier.width(132.dp).combinedClickable(onLongClickLabel = "Opciones", onLongClick = { opciones(s.cancion) }) { mando.tocar(prop.ahora.map { it.cancion }, i, mezcla = true) },
            ) {
                Portada(s.cancion, Modifier.size(132.dp), lado = 320)
                Text(s.cancion.titulo, Modifier.padding(top = 8.dp), if (suena) VioletaClaro else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(s.porque, color = Gris, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Renglon(icono: ImageVector, titulo: String, detalle: String, alTocar: () -> Unit) = Column(Modifier.clickable(onClick = alTocar)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, null, Modifier.size(30.dp), Color.White)
        Column(Modifier.padding(start = 20.dp)) {
            Text(titulo, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Raya)
}

@Composable
private fun Grupos(lugar: Lugar, grupos: List<Pair<String, List<Cancion>>>, icono: ImageVector, volver: () -> Unit, abrir: (String) -> Unit) = Column {
    Barra(lugar.tipo.nombre, volver)
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(grupos, { _, g -> g.first }) { _, (nombre, canciones) ->
            Column(Modifier.clickable { abrir(nombre) }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (lugar.tipo == Tipo.CARPETAS || lugar.tipo == Tipo.GENEROS) Icon(icono, null, Modifier.padding(8.dp).size(36.dp), Violeta)
                    else Portada(canciones.first(), Modifier.size(52.dp), redonda = lugar.tipo == Tipo.ARTISTAS)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(if (lugar.tipo == Tipo.CARPETAS) nombreCarpeta(nombre) else nombre, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(cuantas(canciones.size), color = Gris, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Raya)
            }
        }
    }
}

private fun LazyListScope.renglones(canciones: List<Cancion>, mando: Mando, opciones: ((Cancion, Long?) -> Unit)?, detalle: (Cancion) -> String = { it.artista }) =
    itemsIndexed(canciones, { _, c -> c.id }) { i, c -> FilaCancion(c, detalle(c), c.id == mando.sonando.cancion?.id, opciones?.let { o -> { o(c, null) } }) { mando.tocar(canciones, i) } }

@Composable
fun FilaCancion(c: Cancion, detalle: String, suena: Boolean, opciones: (() -> Unit)?, accion: @Composable () -> Unit = {}, alTocar: () -> Unit) = Column(Modifier.clickable(onClick = alTocar)) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Portada(c, Modifier.size(50.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(c.titulo, color = if (suena) VioletaClaro else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Row {
                Text(detalle, Modifier.weight(1f, false), Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text("  ·  ${tiempo(c.duracion)}", color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
            }
        }
        accion()
        if (opciones != null) Boton(Icons.Filled.MoreVert, "Opciones de ${c.titulo}", opciones)
    }
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Raya)
}

@Composable
private fun ListaCanciones(
    titulo: String, canciones: List<Cancion>, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit,
    ordenable: Boolean = false, buscar: (() -> Unit)? = null, mezcla: Boolean = true, vacio: String = "No hay canciones aquí.",
    detalle: (Cancion) -> String = { it.artista }, menu: (@Composable (() -> Unit) -> Unit)? = null,
) {
    var orden by rememberSaveable { mutableStateOf(Orden.TITULO) }
    var abierto by remember { mutableStateOf(false) }
    val lista = remember(canciones, orden) {
        if (!ordenable) canciones else when (orden) {
            Orden.TITULO -> canciones
            Orden.ARTISTA -> canciones.sortedBy { sinTildes(it.artista) }
            Orden.RECIENTES -> canciones.sortedByDescending { it.agregada }
        }
    }
    val rollo = rememberLazyListState()
    val alcance = rememberCoroutineScope()
    val actual = lista.indexOfFirst { it.id == mando.sonando.cancion?.id }
    Column {
        Barra(titulo, volver) {
            if (actual >= 0 && lista.size > 12) Boton(Icons.Filled.MyLocation, "Ir a la que suena") { alcance.launch { rollo.animateScrollToItem(actual) } }
            if (buscar != null) Boton(Icons.Filled.Search, "Buscar", buscar)
            if (ordenable || menu != null) Box {
                Boton(if (ordenable) Icons.AutoMirrored.Filled.Sort else Icons.Filled.MoreVert, if (ordenable) "Ordenar" else "Opciones de la lista") { abierto = true }
                DropdownMenu(abierto, { abierto = false }) {
                    if (ordenable) Orden.entries.forEach { o -> DropdownMenuItem({ Text(o.nombre, color = if (o == orden) VioletaClaro else Color.White) }, { orden = o; abierto = false }) }
                    menu?.invoke { abierto = false }
                }
            }
        }
        if (lista.isEmpty()) Text(vacio, Modifier.fillMaxWidth().padding(40.dp), Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        else Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), rollo, PaddingValues(bottom = 88.dp)) { renglones(lista, mando, if (mezcla) opciones else null, detalle) }
            if (mezcla) Mezclar(Modifier.align(Alignment.BottomEnd), lista, mando)
        }
    }
}

@Composable
private fun Buscar(col: Coleccion, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (texto.isEmpty()) foco.requestFocus() }
    val halladas = remember(texto, col) { if (texto.isBlank()) emptyList() else filtrar(col.musica, texto) }
    Column(Modifier.imePadding()) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Boton(Icons.AutoMirrored.Filled.ArrowBack, "Volver", volver)
            TextField(
                texto, { texto = it }, Modifier.weight(1f).focusRequester(foco), singleLine = true, placeholder = { Text("Canción, artista o álbum", color = Gris) },
                shape = MaterialTheme.shapes.extraLarge, trailingIcon = { if (texto.isNotEmpty()) Boton(Icons.Filled.Close, "Borrar") { texto = "" } },
                colors = TextFieldDefaults.colors(focusedContainerColor = Panel, unfocusedContainerColor = Panel, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
            )
        }
        if (texto.isNotBlank() && halladas.isEmpty()) Text("No encontré «${texto.trim()}» en su música.", Modifier.fillMaxWidth().padding(40.dp), Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        LazyColumn(Modifier.fillMaxSize()) { renglones(halladas, mando, opciones) }
    }
}

@Composable
private fun MiMemoria(
    col: Coleccion, rec: Recuerdos, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit,
    verVetadas: () -> Unit, guardarCopia: () -> Unit, recuperarCopia: () -> Unit,
) {
    val r = rec.resumen
    var confirmar by remember { mutableStateOf(false) }
    val mas = remember(col, r) { r.masEscuchadas.mapNotNull { (k, n) -> col.clave(k)?.let { it to n } } }
    val veces = remember(mas) { mas.associate { (c, n) -> c.id to if (n == 1) "1 vez" else "$n veces" } }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Barra("Mi memoria", volver) }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val min = r.tiempo / 60_000
                Dato(if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min", "de música", Modifier.weight(1.3f))
                Dato("${r.escuchas}", "escuchas", Modifier.weight(1f))
                Dato("${r.saltos}", "saltadas", Modifier.weight(1f))
            }
        }
        item { Text("Una escucha cuenta desde los 30 segundos. Todo queda en su teléfono, a menos que usted guarde una copia.", Modifier.padding(horizontal = 20.dp), Gris, style = MaterialTheme.typography.bodyMedium) }
        item {
            Column(Modifier.padding(top = 12.dp)) {
                Renglon(Icons.Outlined.Save, "Guardar una copia", "Historial, favoritas y listas; la música no", guardarCopia)
                Renglon(Icons.Outlined.Restore, "Recuperar una copia", "Se suma a lo que ya hay, sin borrar nada") { confirmar = true }
                if (rec.vetadas.isNotEmpty()) Renglon(Icons.Outlined.Block, "No sugeridas", cuantas(col.de(rec.vetadas).size), verVetadas)
            }
        }
        item { Text(if (mas.isEmpty()) "Ponga música y la app empieza a aprender de usted." else "Lo que más escucha", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp, end = 20.dp), Color.White, style = MaterialTheme.typography.titleLarge) }
        renglones(mas.map { it.first }, mando, opciones) { "${veces[it.id]}  ·  ${it.artista}" }
    }
    if (confirmar) AlertDialog(
        { confirmar = false }, title = { Text("Recuperar una copia") }, text = { Text("Escoja el archivo «Molina Music» que guardó. Lo que ya tiene en este teléfono se conserva.") },
        confirmButton = { TextButton({ confirmar = false; recuperarCopia() }) { Text("Escoger archivo", color = VioletaClaro) } },
        dismissButton = { TextButton({ confirmar = false }) { Text("Cancelar", color = Gris) } },
    )
}

@Composable
private fun Dato(valor: String, que: String, m: Modifier) = Column(m.background(Panel, MaterialTheme.shapes.medium).padding(14.dp)) {
    Text(valor, color = VioletaClaro, maxLines = 1, style = MaterialTheme.typography.titleLarge)
    Text(que, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun PedirNombre(titulo: String, inicial: String, cerrar: () -> Unit, listo: (String) -> Unit) {
    var n by rememberSaveable { mutableStateOf(inicial) }
    val aceptar = { if (n.isNotBlank()) { listo(n); cerrar() } }
    AlertDialog(
        cerrar, title = { Text(titulo) },
        text = { OutlinedTextField(n, { n = it.take(60) }, singleLine = true, label = { Text("Nombre") }, keyboardActions = KeyboardActions { aceptar() }) },
        confirmButton = { TextButton(aceptar, enabled = n.isNotBlank()) { Text("Guardar", color = if (n.isNotBlank()) VioletaClaro else Gris) } },
        dismissButton = { TextButton(cerrar) { Text("Cancelar", color = Gris) } },
    )
}
