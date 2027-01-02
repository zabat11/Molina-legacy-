package co.molinalegacy.musica

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    FAVORITAS("Favoritas"), NUEVAS("Añadidas recientemente"), RECIENTES("Reproducidas recientemente"), MAS("Más reproducidas"), VOCES("Audios de voz"), HACE_RATO("Hace rato no la oye"), VETADAS("No sugeridas"), A_MI_MANERA("A mi manera"),
    SONIDO("Sonido"), ORDENAR("Ordenar mi música"), NOMBRES("Nombres por corregir"), REPETIDAS("Canciones repetidas"), OCULTAR("Carpetas ocultas"),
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
    val volver = { ruta = ruta.dropLast(1) }
    BackHandler(ruta.size > 1 && !grande) { volver() }
    BackHandler(grande) { grande = false }
    val favoritas = remember(rec) { rec.favoritas.toSet() }
    val corazon: (Cancion) -> Unit = { c -> val si = c.clave !in favoritas; editar { marcarFavorita(c.clave, si) } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        FondoApp(mando.sonando.cancion, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                if (col == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else Contenido(ruta.last(), col, rec, prop, mando, editar, guardarCopia, recuperarCopia, ajustes, { dormir = true }, { ruta = ruta + it }, volver, avisar) { c, lista -> opciones = c to lista }
                SnackbarHost(avisos, Modifier.align(Alignment.BottomCenter)) { Snackbar(it, containerColor = Color(0xFF25232C), contentColor = Color.White) }
            }
            mando.sonando.cancion?.let { MiniReproductor(it, mando, { grande = true }) { verCola = true } } ?: Spacer(Modifier.navigationBarsPadding())
        }
        AnimatedVisibility(grande && mando.sonando.cancion != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            mando.sonando.cancion?.let { c -> ReproductorGrande(c, c.clave in favoritas, mando, { grande = false }, { verCola = true }, { corazon(c) }, { opciones = c to null }, ajustes.aplicar, { grande = false; if (ruta.last().tipo != Tipo.SONIDO) ruta = ruta + Lugar(Tipo.SONIDO) }) { dormir = true } }
        }
    }
    corregir?.let { c -> CorregirNombre(c, { corregir = null }) { ajustes.taller.corregir(listOf(c to it)) } }
    if (dormir) HojaDormir(mando, avisar) { dormir = false }
    if (verCola && col != null) HojaCola(col, mando) { verCola = false }
    opciones?.let { (c, lista) ->
        HojaOpciones(c, lista, c.clave in favoritas, c.clave in rec.vetadas, rec.listas, mando, editar, { corazon(c) }, { vetar(c, it) }, avisar, if (ajustes.taller.puede && c.mp3) ({ corregir = c }) else null, {
            grande = false; ruta = ruta + Lugar(Tipo.ARTISTA, c.artista)
        }) { opciones = null }
    }
}

@Composable
private fun Contenido(lugar: Lugar, col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, guardarCopia: () -> Unit, recuperarCopia: () -> Unit, ajustes: Ajustes, dormir: () -> Unit, abrir: (Lugar) -> Unit, volver: () -> Unit, avisar: (String) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    fun grupo(g: List<Pair<String, List<Cancion>>>) = g.firstOrNull { it.first == lugar.cual }?.second.orEmpty()
    val varias = Varias(rec.listas, editar, avisar)
    key(lugar) {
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
            Tipo.ALBUMES -> Grupos(lugar, col.albumes, Icons.Filled.Album, volver) { abrir(Lugar(Tipo.ALBUM, it)) }
            Tipo.ARTISTAS -> Grupos(lugar, col.artistas, Icons.Filled.Person, volver) { abrir(Lugar(Tipo.ARTISTA, it)) }
            Tipo.CARPETAS -> Grupos(lugar, col.carpetas, Icons.Filled.Folder, volver) { abrir(Lugar(Tipo.CARPETA, it)) }
            Tipo.GENEROS -> Grupos(lugar, col.generos, Icons.Filled.LibraryMusic, volver) { abrir(Lugar(Tipo.GENERO, it)) }
            Tipo.CANCIONES -> ListaCanciones("Canciones", col.musica, mando, volver, opciones, varias = varias, ordenable = true, buscar = { abrir(Lugar(Tipo.BUSCAR)) }, vacio = "No encontré música en el teléfono. Pase sus MP3 a la carpeta Music y vuelva a abrir la app.")
            Tipo.ALBUM -> ListaCanciones(lugar.cual, grupo(col.albumes), mando, volver, opciones, varias = varias)
            Tipo.ARTISTA -> ListaCanciones(lugar.cual, grupo(col.artistas), mando, volver, opciones, varias = varias)
            Tipo.CARPETA -> ListaCanciones(nombreCarpeta(lugar.cual), grupo(col.carpetas), mando, volver, opciones, varias = varias)
            Tipo.GENERO -> ListaCanciones(lugar.cual, grupo(col.generos), mando, volver, opciones, varias = varias)
            Tipo.VOCES -> ListaCanciones(lugar.tipo.nombre, col.voces, mando, volver, { _, _ -> }, mezcla = false)
            Tipo.FAVORITAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.favoritas) }, mando, volver, opciones, varias = varias, vacio = "Toque el corazón de una canción y aparecerá aquí.")
            Tipo.NUEVAS -> ListaCanciones(lugar.tipo.nombre, col.nuevas, mando, volver, opciones, varias = varias)
            Tipo.RECIENTES -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.resumen.recientes) }, mando, volver, opciones, varias = varias, vacio = "Aquí quedará lo último que escuche.")
            Tipo.MAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.resumen.masEscuchadas.map { it.first }) }, mando, volver, opciones, varias = varias, vacio = "Escuche música y aquí verá sus favoritas de verdad.")
            Tipo.HACE_RATO -> {
                val porque = remember(prop) { prop.haceRato.associate { it.cancion.id to it.porque } }
                ListaCanciones(lugar.tipo.nombre, prop.haceRato.map { it.cancion }, mando, volver, opciones, varias = varias, detalle = { porque[it.id].orEmpty() }, vacio = "Aquí saldrán las que le gustan y lleva dos semanas o más sin poner. Apenas nos estamos conociendo.")
            }
            Tipo.VETADAS -> ListaCanciones(lugar.tipo.nombre, remember(col, rec) { col.de(rec.vetadas) }, mando, volver, opciones, varias = varias, vacio = "No hay canciones por fuera de las sugerencias.")
            Tipo.LISTA -> {
                val l = rec.listas.firstOrNull { "${it.id}" == lugar.cual }
                var renombrar by remember { mutableStateOf(false) }
                var borrar by remember { mutableStateOf(false) }
                ListaCanciones(l?.nombre.orEmpty(), remember(col, l) { col.de(l?.claves.orEmpty()) }, mando, volver, { c, _ -> opciones(c, l?.id) }, varias = Varias(rec.listas, editar, avisar, l?.id), vacio = "Lista vacía. En cualquier canción toque ⋮ y luego «Agregar a una lista».") { cerrar ->
                    DropdownMenuItem({ Text("Cambiar nombre") }, { cerrar(); renombrar = true })
                    DropdownMenuItem({ Text("Borrar lista") }, { cerrar(); borrar = true })
                }
                if (l != null && renombrar) PedirNombre("Cambiar nombre", l.nombre, { renombrar = false }) { n -> editar { renombrarLista(l.id, n) } }
                if (l != null && borrar) AlertDialog(
                    { borrar = false }, title = { Text("¿Borrar «${l.nombre}»?") }, text = { Text("Las canciones siguen en su teléfono.") },
                    confirmButton = { TextButton({ borrar = false; volver(); editar { borrarLista(l.id) }; avisar("Lista borrada") }) { Text("Borrar", color = AcentoClaro) } },
                    dismissButton = { TextButton({ borrar = false }) { Text("Cancelar", color = Gris) } },
                )
            }
        }
    }
}

fun nombreCarpeta(ruta: String) = ruta.substringAfterLast('/').ifEmpty { "Memoria del teléfono" }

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
    { mando.mezclar(canciones) }, modifier.padding(16.dp), shape = androidx.compose.foundation.shape.CircleShape, containerColor = Acento, contentColor = SobreAcento,
) { Icon(Icons.Filled.Shuffle, "Mezclar todo") }

fun icono(p: Pieza): ImageVector = when (p) {
    Pieza.CANCIONES -> Icons.Filled.MusicNote
    Pieza.ALBUMES -> Icons.Filled.Album
    Pieza.ARTISTAS -> Icons.Filled.Person
    Pieza.CARPETAS -> Icons.Filled.Folder
    Pieza.GENEROS -> Icons.Filled.LibraryMusic
    Pieza.MEMORIA -> Icons.Filled.Insights
    Pieza.FAVORITAS -> Icons.Outlined.FavoriteBorder
    Pieza.HACE_RATO -> Icons.Outlined.HourglassEmpty
    Pieza.NUEVAS -> Icons.Outlined.MoreTime
    Pieza.RECIENTES -> Icons.Outlined.History
    Pieza.MAS -> Icons.Outlined.Star
    else -> Icons.Filled.Tune
}

@Composable
private fun Inicio(col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, dormir: () -> Unit, abrir: (Lugar) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    val g = LocalGusto.current
    var crear by remember { mutableStateOf(false) }
    val porNombre = remember(col, rec, prop) {
        fun n(claves: List<String>) = cuantas(col.de(claves).size)
        mapOf(
            Pieza.CANCIONES to "${col.musica.size}", Pieza.ALBUMES to "${col.albumes.size}", Pieza.ARTISTAS to "${col.artistas.size}", Pieza.CARPETAS to "${col.carpetas.size}",
            Pieza.GENEROS to "${col.generos.size}", Pieza.MEMORIA to if (rec.resumen.escuchas == 1) "1 escucha" else "${rec.resumen.escuchas} escuchas",
            Pieza.FAVORITAS to n(rec.favoritas), Pieza.HACE_RATO to cuantas(prop.haceRato.size), Pieza.NUEVAS to cuantas(col.nuevas.size),
            Pieza.RECIENTES to n(rec.resumen.recientes), Pieza.MAS to n(rec.resumen.masEscuchadas.map { it.first }),
        )
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
            item {
                Barra("Molina Music") {
                    if (mando.sonando.dormir != 0L) Boton(Icons.Filled.Bedtime, "Temporizador", AcentoClaro, alTocar = dormir)
                    Boton(Icons.Filled.Palette, "A mi manera") { abrir(Lugar(Tipo.A_MI_MANERA)) }
                    Boton(Icons.Filled.Search, "Buscar") { abrir(Lugar(Tipo.BUSCAR)) }
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        @Composable fun opcion(t: String, i: ImageVector, que: () -> Unit) = DropdownMenuItem({ Text(t) }, { menu = false; que() }, leadingIcon = { Icon(i, null, tint = AcentoClaro) })
                        Boton(Icons.Filled.MoreVert, "Más opciones") { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            opcion("Sonido", Icons.Filled.Equalizer) { abrir(Lugar(Tipo.SONIDO)) }
                            opcion("Temporizador", Icons.Filled.Bedtime, dormir)
                            opcion("Ordenar mi música", Icons.Filled.CleaningServices) { abrir(Lugar(Tipo.ORDENAR)) }
                        }
                    }
                }
            }
            g.visibles(Grupo.INICIO).forEach { bloque ->
                when (bloque) {
                    Pieza.PARA_USTED -> if (prop.ahora.isNotEmpty()) item { ParaUsted(prop, mando) { opciones(it, null) } }
                    Pieza.CUADRICULA -> items(g.visibles(Grupo.CUADROS).chunked(3)) { fila ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            fila.forEach { p ->
                                Column(Modifier.weight(1f).clickable { abrir(Lugar(Tipo.valueOf(p.name))) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(icono(p), null, Modifier.size(38.dp), Acento)
                                    Text(p.nombre, Modifier.padding(top = 8.dp), Color.White, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                                    Text(porNombre.getValue(p), color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    else -> {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Listas", Modifier.weight(1f), Color.White, style = MaterialTheme.typography.titleLarge)
                                Boton(Icons.Filled.Add, "Crear lista") { crear = true }
                            }
                        }
                        items(g.visibles(Grupo.LISTAS)) { p -> Renglon(icono(p), p.nombre, porNombre.getValue(p)) { abrir(Lugar(Tipo.valueOf(p.name))) } }
                        itemsIndexed(rec.listas, { _, l -> l.id }) { _, l -> Renglon(Icons.AutoMirrored.Filled.QueueMusic, l.nombre, cuantas(col.de(l.claves).size)) { abrir(Lugar(Tipo.LISTA, "${l.id}")) } }
                        if (col.voces.isNotEmpty()) item { Renglon(Icons.Outlined.Mic, "Audios de voz", "${col.voces.size} de ElevenLabs, aparte de su música") { abrir(Lugar(Tipo.VOCES)) } }
                    }
                }
            }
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
                Text(s.cancion.titulo, Modifier.padding(top = 8.dp), if (suena) AcentoClaro else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(s.porque, color = Gris, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun Renglon(icono: ImageVector, titulo: String, detalle: String, alTocar: () -> Unit) = Column(Modifier.clickable(onClick = alTocar)) {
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
                    if (lugar.tipo == Tipo.CARPETAS || lugar.tipo == Tipo.GENEROS) Icon(icono, null, Modifier.padding(8.dp).size(36.dp), Acento)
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

private fun LazyListScope.renglones(canciones: List<Cancion>, mando: Mando, opciones: ((Cancion, Long?) -> Unit)?, detalle: (Cancion) -> String = { it.artista }, marcadas: Set<Long> = emptySet(), marcar: ((Long) -> Unit)? = null) =
    itemsIndexed(canciones, { _, c -> c.id }) { i, c ->
        val escoge = marcadas.isNotEmpty() && marcar != null
        FilaCancion(
            c, detalle(c), c.id == mando.sonando.cancion?.id, if (escoge) null else opciones?.let { o -> { o(c, null) } },
            { if (escoge) Checkbox(c.id in marcadas, null, Modifier.size(48.dp)) }, marcar?.let { m -> { m(c.id) } },
        ) { if (escoge) marcar!!(c.id) else mando.tocar(canciones, i) }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilaCancion(c: Cancion, detalle: String, suena: Boolean, opciones: (() -> Unit)?, accion: @Composable () -> Unit = {}, sostener: (() -> Unit)? = null, alTocar: () -> Unit) = Column(Modifier.combinedClickable(onLongClickLabel = "Seleccionar", onLongClick = sostener, onClick = alTocar)) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Portada(c, Modifier.size(50.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(c.titulo, color = if (suena) AcentoClaro else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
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
    detalle: (Cancion) -> String = { it.artista }, varias: Varias? = null, menu: (@Composable (() -> Unit) -> Unit)? = null,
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
    var ids by rememberSaveable { mutableStateOf(listOf<Long>()) }
    val marcadas = remember(ids, lista) { ids.toHashSet().let { m -> lista.filter { it.id in m } } }
    val soltar = { ids = emptyList() }
    BackHandler(marcadas.isNotEmpty()) { soltar() }
    Column {
        if (marcadas.isNotEmpty() && varias != null) BarraVarias(marcadas, lista.size, varias, mando, { ids = lista.map { it.id } }, soltar)
        else Barra(titulo, volver) {
            if (actual >= 0 && lista.size > 12) Boton(Icons.Filled.MyLocation, "Ir a la que suena") { alcance.launch { rollo.animateScrollToItem(actual) } }
            if (buscar != null) Boton(Icons.Filled.Search, "Buscar", buscar)
            if (ordenable || menu != null) Box {
                Boton(if (ordenable) Icons.AutoMirrored.Filled.Sort else Icons.Filled.MoreVert, if (ordenable) "Ordenar" else "Opciones de la lista") { abierto = true }
                DropdownMenu(abierto, { abierto = false }) {
                    if (ordenable) Orden.entries.forEach { o -> DropdownMenuItem({ Text(o.nombre, color = if (o == orden) AcentoClaro else Color.White) }, { orden = o; abierto = false }) }
                    menu?.invoke { abierto = false }
                }
            }
        }
        if (lista.isEmpty()) Text(vacio, Modifier.fillMaxWidth().padding(40.dp), Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        else Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), rollo, PaddingValues(bottom = 88.dp)) { renglones(lista, mando, if (mezcla) opciones else null, detalle, marcadas.mapTo(HashSet()) { it.id }, if (varias == null || !mezcla) null else { id -> ids = if (id in ids) ids - id else ids + id }) }
            if (mezcla && marcadas.isEmpty()) Mezclar(Modifier.align(Alignment.BottomEnd), lista, mando)
        }
    }
}

private class Varias(val listas: List<Lista>, val editar: Editar, val avisar: (String) -> Unit, val enLista: Long? = null)

/** Lo que se puede hacer de una vez con las canciones marcadas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarraVarias(marcadas: List<Cancion>, total: Int, v: Varias, mando: Mando, todas: () -> Unit, soltar: () -> Unit) {
    var hoja by remember { mutableStateOf(false) }
    var elegir by remember { mutableStateOf(false) }
    var crear by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val claves = marcadas.map { it.clave }
    val cuantas = cuantas(marcadas.size)
    fun listo(aviso: String) { v.avisar(aviso); soltar() }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Boton(Icons.Filled.Close, "Dejar de seleccionar", soltar)
        Text("${marcadas.size}", Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "$cuantas seleccionadas" }, AcentoClaro, style = MaterialTheme.typography.titleLarge)
        if (marcadas.size < total) Boton(Icons.Filled.SelectAll, "Seleccionar todas", todas)
        Boton(Icons.Filled.PlayArrow, "Reproducir las seleccionadas") { mando.tocar(marcadas, 0); soltar() }
        Boton(Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a una lista") { elegir = true }
        Boton(Icons.Filled.MoreVert, "Más acciones") { hoja = true }
    }
    if (hoja) ModalBottomSheet({ hoja = false }, containerColor = Panel) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Opcion(Icons.Filled.SkipNext, "Que suenen después de esta") { mando.ponerDeSiguiente(marcadas); listo("$cuantas: suenan después de esta") }
            Opcion(Icons.AutoMirrored.Filled.QueueMusic, "Poner al final de la cola") { mando.alFinal(marcadas); listo("$cuantas al final de la cola") }
            Opcion(Icons.Filled.FavoriteBorder, "Marcar favoritas") { v.editar { marcarFavoritas(claves) }; listo("$cuantas en favoritas") }
            if (v.enLista != null) Opcion(Icons.Filled.RemoveCircleOutline, "Quitar de esta lista") { v.editar { quitar(v.enLista, claves) }; listo("$cuantas por fuera de la lista") }
            Opcion(Icons.Filled.Share, "Compartir") { compartir(ctx, marcadas); soltar() }
        }
    }
    if (elegir && !crear) ModalBottomSheet({ elegir = false }, containerColor = Panel) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Opcion(Icons.Filled.Add, "Nueva lista") { crear = true }
            v.listas.forEach { l -> Opcion(Icons.AutoMirrored.Filled.QueueMusic, l.nombre) { v.editar { agregar(l.id, claves) }; listo("$cuantas en «${l.nombre}»") } }
        }
    }
    if (crear) PedirNombre("Nueva lista", "", { crear = false; elegir = false }) { n -> v.editar { agregar(crearLista(n), claves) }; listo("$cuantas en «${n.trim()}»") }
}

/** Android muestra a quién o a qué aplicación enviarlas. */
fun compartir(ctx: Context, canciones: List<Cancion>) {
    val uris = ArrayList(canciones.take(100).map { it.uri })
    val envio = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (uris.size == 1) envio.putExtra(Intent.EXTRA_STREAM, uris[0]) else envio.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    envio.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    ctx.startActivity(Intent.createChooser(envio, null))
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
                Renglon(Icons.Outlined.Save, "Guardar una copia", "Historial, favoritas, listas y su diseño; la música no", guardarCopia)
                Renglon(Icons.Outlined.Restore, "Recuperar una copia", "Se suma a lo que ya hay, sin borrar nada") { confirmar = true }
                if (rec.vetadas.isNotEmpty()) Renglon(Icons.Outlined.Block, "No sugeridas", cuantas(col.de(rec.vetadas).size), verVetadas)
            }
        }
        item { Text(if (mas.isEmpty()) "Ponga música y la app empieza a aprender de usted." else "Lo que más escucha", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp, end = 20.dp), Color.White, style = MaterialTheme.typography.titleLarge) }
        renglones(mas.map { it.first }, mando, opciones, { "${veces[it.id]}  ·  ${it.artista}" })
    }
    if (confirmar) AlertDialog(
        { confirmar = false }, title = { Text("Recuperar una copia") }, text = { Text("Escoja el archivo «Molina Music» que guardó. Lo que ya tiene en este teléfono se conserva; el diseño cambia al de la copia.") },
        confirmButton = { TextButton({ confirmar = false; recuperarCopia() }) { Text("Escoger archivo", color = AcentoClaro) } },
        dismissButton = { TextButton({ confirmar = false }) { Text("Cancelar", color = Gris) } },
    )
}

@Composable
private fun Dato(valor: String, que: String, m: Modifier) = Column(m.background(Panel, MaterialTheme.shapes.medium).padding(14.dp)) {
    Text(valor, color = AcentoClaro, maxLines = 1, style = MaterialTheme.typography.titleLarge)
    Text(que, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun PedirNombre(titulo: String, inicial: String, cerrar: () -> Unit, listo: (String) -> Unit) {
    var n by rememberSaveable { mutableStateOf(inicial) }
    val aceptar = { if (n.isNotBlank()) { listo(n); cerrar() } }
    AlertDialog(
        cerrar, title = { Text(titulo) },
        text = { OutlinedTextField(n, { n = it.take(60) }, singleLine = true, label = { Text("Nombre") }, keyboardActions = KeyboardActions { aceptar() }) },
        confirmButton = { TextButton(aceptar, enabled = n.isNotBlank()) { Text("Guardar", color = if (n.isNotBlank()) AcentoClaro else Gris) } },
        dismissButton = { TextButton(cerrar) { Text("Cancelar", color = Gris) } },
    )
}
