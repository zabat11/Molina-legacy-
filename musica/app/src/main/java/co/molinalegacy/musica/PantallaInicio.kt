package co.molinalegacy.musica

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Composable
internal fun Inicio(col: Coleccion, rec: Recuerdos, prop: Propuestas, mando: Mando, editar: Editar, dormir: () -> Unit, abrir: (Lugar) -> Unit, opciones: (Cancion, Long?) -> Unit) {
    val g = LocalGusto.current
    var crear by remember { mutableStateOf(false) }
    // Las canciones de cada sección: de aquí salen la cuenta y las carátulas.
    val grupos = remember(col, rec, prop) {
        mapOf(
            Pieza.CANCIONES to col.nuevas, Pieza.ALBUMES to col.albumes.map { it.second.first() }, Pieza.ARTISTAS to col.artistas.map { it.second.first() },
            Pieza.FAVORITAS to col.de(rec.favoritas), Pieza.HACE_RATO to prop.haceRato.map { it.cancion }, Pieza.NUEVAS to col.nuevas,
            Pieza.RECIENTES to col.de(rec.resumen.recientes), Pieza.MAS to col.de(rec.resumen.masEscuchadas.map { it.first }),
        )
    }
    fun cuenta(p: Pieza) = when (p) {
        Pieza.CANCIONES -> "${col.musica.size}"; Pieza.ALBUMES -> "${col.albumes.size}"; Pieza.ARTISTAS -> "${col.artistas.size}"; Pieza.CARPETAS -> "${col.carpetas.size}"; Pieza.GENEROS -> "${col.generos.size}"
        Pieza.MEMORIA -> if (rec.resumen.escuchas == 1) "1 escucha" else "${rec.resumen.escuchas} escuchas"
        else -> cuantas(grupos[p].orEmpty().size)
    }
    val paraUsted = Pieza.PARA_USTED in g && prop.ahora.isNotEmpty()
    Column {
        Encabezado(mando, dormir, abrir)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (col.musica.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = Medida.borde, vertical = 4.dp), Arrangement.spacedBy(10.dp)) {
                    if (paraUsted) BotonFuerte("Mi mezcla", Modifier.weight(1f), Icons.Rounded.AllInclusive) { mando.miMezcla() }
                    BotonSuave("Aleatorio", Modifier.weight(1f), Icons.Rounded.Shuffle) { mando.mezclar(col.musica) }
                }
            }
            g.visibles(Grupo.INICIO).forEach { bloque ->
                when (bloque) {
                    Pieza.PARA_USTED -> if (paraUsted) item { ParaUsted(prop, mando) { opciones(it, null) } }
                    Pieza.CUADRICULA -> {
                        val cuadros = g.visibles(Grupo.CUADROS)
                        if (cuadros.isNotEmpty()) item { Titulo("Su biblioteca", modifier = Modifier.padding(top = Medida.seccion)) }
                        // Las dos primeras mandan; las demás acompañan.
                        itemsIndexed(cuadros.chunked(2)) { n, par ->
                            Row(Modifier.padding(horizontal = Medida.borde, vertical = 5.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
                                par.forEach { p ->
                                    val ir = { abrir(Lugar(Tipo.valueOf(p.name))) }
                                    if (n == 0) CuadroGrande(p, cuenta(p), grupos[p].orEmpty(), Modifier.weight(1f).fillMaxHeight(), ir) else CuadroChico(p, cuenta(p), Modifier.weight(1f).fillMaxHeight(), ir)
                                }
                            }
                        }
                    }
                    else -> {
                        val automaticas = g.visibles(Grupo.LISTAS)
                        if (automaticas.isNotEmpty()) item {
                            Titulo("Listas automáticas", "Se arman solas con lo que usted escucha", Modifier.padding(top = Medida.seccion))
                            LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = Medida.borde), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(automaticas, { it.name }) { p -> ListaSola(p, cuenta(p), grupos[p].orEmpty()) { abrir(Lugar(Tipo.valueOf(p.name))) } }
                            }
                        }
                        item { Titulo("Listas de reproducción", modifier = Modifier.padding(top = Medida.seccion, bottom = 4.dp)) { Boton(Icons.Rounded.Add, "Crear lista") { crear = true } } }
                        items(rec.listas, { it.id }) { l ->
                            val canciones = remember(col, l) { col.de(l.claves) }
                            Renglon(l.nombre, cuantas(canciones.size), { Mosaico(canciones, Icons.Rounded.LibraryMusic, Modifier.size(Medida.portada)) }) { abrir(Lugar(Tipo.LISTA, "${l.id}")) }
                        }
                        if (rec.listas.isEmpty()) item { Nota("Todavía no tiene listas suyas. Toque + para crear la primera.") }
                        if (col.voces.isNotEmpty()) item { Renglon(Icons.Rounded.Mic, "Audios de voz", "${col.voces.size} de ElevenLabs, aparte de su música") { abrir(Lugar(Tipo.VOCES)) } }
                    }
                }
            }
        }
    }
    if (crear) PedirNombre("Nueva lista", "", { crear = false }) { n -> editar { crearLista(n) } }
}

@Composable
private fun Encabezado(mando: Mando, dormir: () -> Unit, abrir: (Lugar) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = Medida.borde, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    val letra = MaterialTheme.typography.titleLarge
    BasicText(
        buildAnnotatedString { append("MOLINA "); withStyle(SpanStyle(Gris, fontWeight = FontWeight.Normal)) { append("MUSIC") } },
        Modifier.weight(1f).semantics { heading(); contentDescription = "Molina Music" }, letra.copy(Blanco, fontWeight = FontWeight.Bold, letterSpacing = .05.em), maxLines = 1, autoSize = TextAutoSize.StepBased(13.sp, letra.fontSize, .5.sp),
    )
    if (mando.sonando.dormir != 0L) Boton(Icons.Rounded.Bedtime, "Temporizador", AcentoClaro, alTocar = dormir)
    Boton(Icons.Rounded.Search, "Buscar") { abrir(Lugar(Tipo.BUSCAR)) }
    Boton(Icons.Rounded.Palette, "A mi manera") { abrir(Lugar(Tipo.A_MI_MANERA)) }
    Box {
        var menu by remember { mutableStateOf(false) }
        Boton(Icons.Rounded.MoreVert, "Más opciones") { menu = true }
        Menu(menu, { menu = false }) {
            EnMenu("Sonido", Icons.Rounded.Equalizer) { menu = false; abrir(Lugar(Tipo.SONIDO)) }
            EnMenu("Temporizador", Icons.Rounded.Bedtime) { menu = false; dormir() }
            EnMenu("Ordenar mi música", Icons.Rounded.CleaningServices) { menu = false; abrir(Lugar(Tipo.ORDENAR)) }
        }
    }
}

/** La mejor idea del momento va en grande; las otras, en fila. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ParaUsted(prop: Propuestas, mando: Mando, opciones: (Cancion) -> Unit) = Column(Modifier.padding(top = 20.dp)) {
    val todas = prop.ahora.map { it.cancion }
    val actual = mando.sonando.cancion?.id
    Titulo("Para usted ahora", if (prop.escuchadas < 20) "Apenas lo estoy conociendo: cada canción me enseña" else prop.momento)
    val s = prop.ahora.first()
    Row(
        Modifier.padding(horizontal = Medida.borde).padding(top = 12.dp).fillMaxWidth().clip(Forma.tarjeta).background(Superficie)
            .combinedClickable(onLongClickLabel = "Opciones", onLongClick = { opciones(s.cancion) }) { mando.tocar(todas, 0, mezcla = true) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portada(s.cancion, Modifier.size(124.dp), lado = 320, forma = Forma.portadaGrande)
        Column(Modifier.weight(1f).padding(start = Medida.grande)) {
            Text(s.cancion.titulo, color = if (s.cancion.id == actual) AcentoClaro else Blanco, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
            Text(s.cancion.artista, Modifier.padding(top = 2.dp), Blanco.copy(alpha = .8f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.porque, Modifier.weight(1f).padding(end = 8.dp), Gris, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Box(Modifier.size(44.dp).background(Acento, CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(26.dp), SobreAcento) }
            }
        }
    }
    if (todas.size > 1) LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = Medida.borde), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(prop.ahora.drop(1), { _, x -> x.cancion.id }) { i, x ->
            Column(Modifier.width(140.dp).combinedClickable(onLongClickLabel = "Opciones", onLongClick = { opciones(x.cancion) }) { mando.tocar(todas, i + 1, mezcla = true) }) {
                Portada(x.cancion, Modifier.size(140.dp), lado = 320, forma = Forma.portadaGrande)
                Text(x.cancion.titulo, Modifier.padding(top = 10.dp), if (x.cancion.id == actual) AcentoClaro else Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(x.porque, color = Gris, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CuadroGrande(p: Pieza, cuenta: String, canciones: List<Cancion>, modifier: Modifier, ir: () -> Unit) = Box(modifier.heightIn(min = 116.dp).clip(Forma.tarjeta).background(Superficie).clickable(onClick = ir)) {
    val dos = remember(canciones) { canciones.distinctBy { it.album + it.artista }.take(2) }
    // Dos carátulas de esa sección, asomadas en la esquina.
    Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(76.dp, 60.dp).clearAndSetSemantics {}) {
        dos.getOrNull(1)?.let { Portada(it, Modifier.align(Alignment.CenterEnd).size(46.dp), redonda = p == Pieza.ARTISTAS) }
        dos.firstOrNull()?.let { Box(Modifier.align(Alignment.CenterStart).background(Superficie, if (p == Pieza.ARTISTAS) CircleShape else Forma.portada).padding(end = 3.dp)) { Portada(it, Modifier.size(58.dp), redonda = p == Pieza.ARTISTAS) } }
    }
    Icon(icono(p), null, Modifier.padding(14.dp).size(26.dp), AcentoClaro)
    Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = 12.dp, top = 76.dp)) {
        Text(p.nombre, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        Text(cuenta, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CuadroChico(p: Pieza, cuenta: String, modifier: Modifier, ir: () -> Unit) = Row(modifier.heightIn(min = 60.dp).clip(Forma.portadaGrande).background(Superficie).clickable(onClick = ir).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icono(p), null, Modifier.size(22.dp), AcentoClaro)
    Column(Modifier.padding(start = 12.dp)) {
        Text(p.nombre, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(cuenta, color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ListaSola(p: Pieza, cuenta: String, canciones: List<Cancion>, ir: () -> Unit) = Column(Modifier.width(140.dp).clickable(onClick = ir)) {
    Box {
        Mosaico(canciones, icono(p), Modifier.size(140.dp), Forma.portadaGrande)
        if (canciones.isNotEmpty()) Box(Modifier.padding(8.dp).size(32.dp).background(Negro.copy(alpha = .82f), CircleShape), Alignment.Center) { Icon(icono(p), null, Modifier.size(18.dp), AcentoClaro) }
    }
    Text(p.nombre, Modifier.padding(top = 10.dp), Blanco, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
    Text(cuenta, color = Gris, maxLines = 1, style = MaterialTheme.typography.bodySmall)
}
