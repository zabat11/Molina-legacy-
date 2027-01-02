package co.molinalegacy.musica

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Para pasar de canciones a álbumes o artistas sin devolverse al inicio. Salen las que usted tiene visibles. */
@Composable
internal fun Pestanas(actual: Tipo, cambiar: (Lugar) -> Unit) {
    val g = LocalGusto.current
    val todas = g.de(Grupo.CUADROS).filter { it != Pieza.MEMORIA && (it in g || it.name == actual.name) }
    Box(Modifier.padding(bottom = 6.dp)) { Opciones(todas.map { it.nombre }, todas.indexOfFirst { it.name == actual.name }) { i -> if (todas[i].name != actual.name) cambiar(Lugar(Tipo.valueOf(todas[i].name))) } }
}

@Composable
internal fun Grupos(tipo: Tipo, grupos: List<Pair<String, List<Cancion>>>, volver: () -> Unit, cambiar: (Lugar) -> Unit, abrir: (String) -> Unit) = Column {
    Barra("Biblioteca", volver)
    Pestanas(tipo, cambiar)
    if (grupos.isEmpty()) Vacio("Aquí saldrá su música cuando la haya en el teléfono.")
    else if (tipo == Tipo.CARPETAS) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(grupos, { it.first }) { (ruta, canciones) -> Renglon(Icons.Rounded.Folder, nombreCarpeta(ruta), "${cuantas(canciones.size)} · ${ruta.ifEmpty { "Carpeta principal" }}") { abrir(ruta) } }
    } else LazyVerticalGrid(GridCells.Adaptive(132.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(Medida.grande, 8.dp, Medida.grande, 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(grupos, { it.first }) { (nombre, canciones) ->
            val artista = tipo == Tipo.ARTISTAS
            Column(Modifier.clip(Forma.tarjeta).clickable { abrir(nombre) }.padding(8.dp), horizontalAlignment = if (artista) Alignment.CenterHorizontally else Alignment.Start) {
                val m = Modifier.fillMaxWidth().aspectRatio(1f)
                if (tipo == Tipo.GENEROS) Mosaico(canciones, Icons.Rounded.LibraryMusic, m, Forma.portadaGrande) else Portada(canciones.first(), m, redonda = artista, lado = 320, forma = Forma.portadaGrande)
                Text(nombre, Modifier.padding(top = 10.dp), Blanco, textAlign = if (artista) TextAlign.Center else null, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(if (tipo == Tipo.ALBUMES) canciones.map { it.artista }.distinct().let { if (it.size == 1) it[0] else "Varios artistas" } else cuantas(canciones.size), color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun LazyListScope.renglones(canciones: List<Cancion>, mando: Mando, opciones: ((Cancion, Long?) -> Unit)?, detalle: (Cancion) -> String = { it.artista }, marcadas: Set<Long> = emptySet(), marcar: ((Long) -> Unit)? = null) =
    itemsIndexed(canciones, { _, c -> c.id }) { i, c ->
        val escoge = marcadas.isNotEmpty() && marcar != null
        FilaCancion(
            c, detalle(c), c.id == mando.sonando.cancion?.id, if (escoge) null else opciones?.let { o -> { o(c, null) } },
            { if (escoge) Checkbox(c.id in marcadas, null, Modifier.size(48.dp), colors = CheckboxDefaults.colors(Acento, Gris, SobreAcento)) }, marcar?.let { m -> { m(c.id) } }, c.id in marcadas,
        ) { if (escoge) marcar!!(c.id) else mando.tocar(canciones, i) }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilaCancion(c: Cancion, detalle: String, suena: Boolean, opciones: (() -> Unit)?, accion: @Composable () -> Unit = {}, sostener: (() -> Unit)? = null, marcada: Boolean = false, alTocar: () -> Unit) = Row(
    Modifier.fillMaxWidth().background(if (marcada) Acento.copy(alpha = .16f) else Color.Transparent).combinedClickable(onLongClickLabel = "Seleccionar", onLongClick = sostener, onClick = alTocar).padding(start = Medida.borde, top = 7.dp, bottom = 7.dp, end = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(Medida.portada).clip(Forma.portada), Alignment.Center) {
        Portada(c, Modifier.fillMaxSize())
        if (suena) Box(Modifier.fillMaxSize().background(Negro.copy(alpha = .66f)), Alignment.Center) { Icon(Icons.Rounded.GraphicEq, "Está sonando", Modifier.size(26.dp), AcentoClaro) }
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(c.titulo, color = if (suena) AcentoClaro else Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.padding(top = 1.dp)) {
            Text(detalle, Modifier.weight(1f, false), Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text("  ·  ${tiempo(c.duracion)}", color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
        }
    }
    accion()
    if (opciones != null) Boton(Icons.Rounded.MoreVert, "Opciones de ${c.titulo}", Gris, alTocar = opciones)
}

/** Portada y título en grande para un álbum, un artista o una lista. */
internal class Cabeza(val icono: ImageVector, val redonda: Boolean = false)

private fun largo(ms: Long): String { val m = ms / 60_000; return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" }

@Composable
internal fun ListaCanciones(
    titulo: String, canciones: List<Cancion>, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit, cabeza: Cabeza? = null,
    ordenable: Boolean = false, buscar: (() -> Unit)? = null, mezcla: Boolean = true, vacio: String = "No hay canciones aquí.",
    detalle: (Cancion) -> String = { it.artista }, varias: Varias? = null, encima: @Composable () -> Unit = {}, menu: (@Composable (() -> Unit) -> Unit)? = null,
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
    // El nombre ya está en grande; sube a la barra cuando ese se va de la vista.
    val arriba by remember { derivedStateOf { rollo.firstVisibleItemIndex > 0 } }
    Column {
        if (marcadas.isNotEmpty() && varias != null) BarraVarias(marcadas, lista.size, varias, mando, { ids = lista.map { it.id } }, soltar)
        else Barra(if (cabeza == null || arriba) titulo else "", volver) {
            if (actual >= 0 && lista.size > 12) Boton(Icons.Rounded.MyLocation, "Ir a la que suena") { alcance.launch { rollo.animateScrollToItem(actual + 1) } }
            if (buscar != null) Boton(Icons.Rounded.Search, "Buscar", buscar)
            if (ordenable || menu != null) Box {
                Boton(if (ordenable) Icons.AutoMirrored.Rounded.Sort else Icons.Rounded.MoreVert, if (ordenable) "Ordenar" else "Opciones de la lista") { abierto = true }
                Menu(abierto, { abierto = false }) {
                    if (ordenable) Orden.entries.forEach { o -> EnMenu(o.nombre, si = o == orden) { orden = o; abierto = false } }
                    menu?.invoke { abierto = false }
                }
            }
        }
        encima()
        LazyColumn(Modifier.fillMaxSize(), rollo, PaddingValues(bottom = 24.dp)) {
            item("cabeza") {
                val cuenta = remember(lista) { "${cuantas(lista.size)} · ${largo(lista.sumOf { it.duracion })}" }
                if (cabeza != null) Row(Modifier.padding(start = Medida.borde, end = Medida.borde, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Mosaico(lista, cabeza.icono, Modifier.size(128.dp), if (cabeza.redonda) CircleShape else Forma.portadaGrande, 320)
                    Column(Modifier.padding(start = 18.dp)) {
                        Text(titulo, color = Blanco, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
                        if (lista.isNotEmpty()) Text(cuenta, Modifier.padding(top = 6.dp), Gris, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (lista.isNotEmpty() && mezcla) Row(Modifier.fillMaxWidth().padding(start = Medida.borde, end = Medida.grande, top = 4.dp, bottom = 10.dp), Arrangement.spacedBy(10.dp, Alignment.End), Alignment.CenterVertically) {
                    if (cabeza == null) Text(cuenta, Modifier.weight(1f), Gris, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                    Box(Modifier.background(SuperficieAlta, CircleShape)) { Boton(Icons.Rounded.Shuffle, "Mezclar todo", Blanco) { mando.mezclar(lista) } }
                    BotonRedondo(Icons.Rounded.PlayArrow, "Reproducir desde la primera") { mando.tocar(lista, 0) }
                }
            }
            if (lista.isEmpty()) item { Vacio(vacio, cabeza?.icono ?: Icons.Rounded.MusicNote) }
            renglones(lista, mando, if (mezcla) opciones else null, detalle, marcadas.mapTo(HashSet()) { it.id }, if (varias == null || !mezcla) null else { id -> ids = if (id in ids) ids - id else ids + id })
        }
    }
}

internal class Varias(val listas: List<Lista>, val editar: Editar, val avisar: (String) -> Unit, val enLista: Long? = null)

/** Lo que se puede hacer de una vez con las canciones marcadas. */
@Composable
private fun BarraVarias(marcadas: List<Cancion>, total: Int, v: Varias, mando: Mando, todas: () -> Unit, soltar: () -> Unit) {
    var hoja by remember { mutableStateOf(false) }
    var elegir by remember { mutableStateOf(false) }
    var crear by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val claves = marcadas.map { it.clave }
    val cuantas = cuantas(marcadas.size)
    fun listo(aviso: String) { v.avisar(aviso); soltar() }
    Row(Modifier.fillMaxWidth().background(Superficie).heightIn(min = 60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Boton(Icons.Rounded.Close, "Dejar de seleccionar", soltar)
        Text("${marcadas.size}", Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = "$cuantas seleccionadas" }, AcentoClaro, style = MaterialTheme.typography.titleLarge)
        if (marcadas.size < total) Boton(Icons.Rounded.SelectAll, "Seleccionar todas", todas)
        Boton(Icons.Rounded.PlayArrow, "Reproducir las seleccionadas") { mando.tocar(marcadas, 0); soltar() }
        Boton(Icons.AutoMirrored.Rounded.PlaylistAdd, "Agregar a una lista") { elegir = true }
        Boton(Icons.Rounded.MoreVert, "Más acciones") { hoja = true }
    }
    if (hoja) Hoja({ hoja = false }, "$cuantas") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Opcion(Icons.Rounded.SkipNext, "Que suenen después de esta") { mando.ponerDeSiguiente(marcadas); listo("$cuantas: suenan después de esta") }
            Opcion(Icons.AutoMirrored.Rounded.QueueMusic, "Poner al final de la cola") { mando.alFinal(marcadas); listo("$cuantas al final de la cola") }
            Opcion(Icons.Rounded.FavoriteBorder, "Marcar favoritas") { v.editar { marcarFavoritas(claves) }; listo("$cuantas en favoritas") }
            if (v.enLista != null) Opcion(Icons.Rounded.RemoveCircleOutline, "Quitar de esta lista") { v.editar { quitar(v.enLista, claves) }; listo("$cuantas por fuera de la lista") }
            Opcion(Icons.Rounded.Share, "Compartir") { compartir(ctx, marcadas); soltar() }
        }
    }
    if (elegir && !crear) Hoja({ elegir = false }, "Agregar a una lista") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Opcion(Icons.Rounded.Add, "Nueva lista") { crear = true }
            v.listas.forEach { l -> Opcion(Icons.Rounded.LibraryMusic, l.nombre) { v.editar { agregar(l.id, claves) }; listo("$cuantas en «${l.nombre}»") } }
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
internal fun Buscar(col: Coleccion, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit) {
    var texto by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (texto.isEmpty()) foco.requestFocus() }
    val halladas = remember(texto, col) { if (texto.isBlank()) emptyList() else filtrar(col.musica, texto) }
    Column(Modifier.imePadding()) {
        Row(Modifier.padding(start = 6.dp, end = Medida.grande, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Boton(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", volver)
            TextField(
                texto, { texto = it }, Modifier.weight(1f).focusRequester(foco), singleLine = true, placeholder = { Text("Canción, artista o álbum", color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                shape = CircleShape, leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Gris) }, trailingIcon = { if (texto.isNotEmpty()) Boton(Icons.Rounded.Close, "Borrar") { texto = "" } },
                colors = TextFieldDefaults.colors(focusedContainerColor = SuperficieAlta, unfocusedContainerColor = SuperficieAlta, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = AcentoClaro),
            )
        }
        when {
            texto.isBlank() -> Vacio("Escriba lo que recuerde: un pedazo del título, el artista o el álbum. Las tildes no importan.", Icons.Rounded.Search)
            halladas.isEmpty() -> Vacio("No encontré «${texto.trim()}» en su música.", Icons.Rounded.SearchOff)
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item { Nota(cuantas(halladas.size)) }
                renglones(halladas, mando, opciones)
            }
        }
    }
}

@Composable
internal fun MiMemoria(
    col: Coleccion, rec: Recuerdos, mando: Mando, volver: () -> Unit, opciones: (Cancion, Long?) -> Unit,
    verVetadas: () -> Unit, guardarCopia: () -> Unit, recuperarCopia: () -> Unit,
) {
    val r = rec.resumen
    var confirmar by remember { mutableStateOf(false) }
    val mas = remember(col, r) { r.masEscuchadas.mapNotNull { (k, n) -> col.clave(k)?.let { it to n } } }
    val veces = remember(mas) { mas.associate { (c, n) -> c.id to if (n == 1) "1 vez" else "$n veces" } }
    Column {
        Barra("Mi memoria", volver)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Tarjeta {
                    Column(Modifier.padding(horizontal = Medida.grande, vertical = 4.dp)) {
                        Text(largo(r.tiempo), color = Blanco, style = MaterialTheme.typography.headlineMedium)
                        Text("de música con usted", color = Gris, style = MaterialTheme.typography.bodyMedium)
                        HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Raya)
                        Row { Dato("${r.escuchas}", "escuchas", Modifier.weight(1f)); Dato("${r.saltos}", "saltadas", Modifier.weight(1f)) }
                    }
                }
                Nota("Una escucha cuenta desde los 30 segundos. Todo queda en su teléfono, a menos que usted guarde una copia.", Modifier.padding(top = 6.dp, bottom = 10.dp))
                Renglon(Icons.Rounded.Save, "Guardar una copia", "Historial, favoritas, listas y su diseño; la música no", guardarCopia)
                Renglon(Icons.Rounded.Restore, "Recuperar una copia", "Se suma a lo que ya hay, sin borrar nada") { confirmar = true }
                if (rec.vetadas.isNotEmpty()) Renglon(Icons.Rounded.Block, "No sugeridas", cuantas(col.de(rec.vetadas).size), verVetadas)
                if (mas.isNotEmpty()) Titulo("Lo que más escucha", modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)) else Vacio("Ponga música y la app empieza a aprender de usted.", Icons.Rounded.Insights)
            }
            renglones(mas.map { it.first }, mando, opciones, { "${veces[it.id]}  ·  ${it.artista}" })
        }
    }
    if (confirmar) Dialogo("Recuperar una copia", "Escoger archivo", { confirmar = false; recuperarCopia() }, { confirmar = false }, "Escoja el archivo «Molina Music» que guardó. Lo que ya tiene en este teléfono se conserva; el diseño cambia al de la copia.")
}

@Composable
private fun Dato(valor: String, que: String, m: Modifier) = Column(m) {
    Text(valor, color = AcentoClaro, maxLines = 1, style = MaterialTheme.typography.titleLarge)
    Text(que, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
}
