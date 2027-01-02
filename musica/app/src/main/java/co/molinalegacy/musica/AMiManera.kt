package co.molinalegacy.musica

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Lo que la pantalla «A mi manera» necesita de afuera. */
class Ajustes(
    val gusto: Gusto = Gusto(), val aplicar: (Gusto) -> Unit = {}, val pedirFoto: () -> Unit = {},
    val fotoNueva: String? = null, val fotoTomada: () -> Unit = {},
    val sonido: Sonido = Sonido(), val ponerSonido: (Sonido) -> Unit = {}, val taller: Taller = Taller(),
)

/** Qué tan claras son las partes más claras de la imagen, de 0 a 1. */
private fun brillo(b: Bitmap): Float {
    val chica = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true)
    val p = IntArray(576).also { chica.getPixels(it, 0, 24, 0, 0, 24, 24) }
    return p.map { maxOf(it shr 16 and 255, it shr 8 and 255, it and 255) / 255f }.sorted()[547]
}

@Composable
private fun foto(nombre: String): Bitmap? {
    val ctx = LocalContext.current
    return produceState<Bitmap?>(null, nombre) {
        value = if (nombre.isEmpty()) null else withContext(Dispatchers.IO) { BitmapFactory.decodeFile(File(ctx.filesDir, nombre).path) }
    }.value
}

@Composable
fun FondoApp(cancion: Cancion?, modifier: Modifier = Modifier) {
    val g = LocalGusto.current
    val imagen = when (g.fondo) { Fondo.FOTO -> foto(g.foto); Fondo.CARATULA -> cancion?.let { caratula(it, 720) }; else -> null }
    Box(modifier.background(Negro).clipToBounds(), Alignment.Center) {
        if (g.fondo == Fondo.NEGRO) { Box(Modifier.fillMaxSize().background(Color.Black)); return@Box }
        if (imagen == null) { Image(painterResource(R.drawable.lobo), null, Modifier.fillMaxWidth(.72f).widthIn(max = 420.dp), alpha = .26f); return@Box } // tenue para que se lea la lista
        val velo = remember(imagen) { veloMinimo(brillo(imagen)) }
        Image(remember(imagen) { imagen.asImageBitmap() }, null, Modifier.fillMaxSize().blur((g.desenfoque * 60).dp), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = velo + (1 - velo) * g.oscuro * .9f)))
    }
}

private val guardaGusto = Saver<Gusto, String>({ it.aTexto() }, { Gusto.deTexto(it) })

@Composable
fun AMiManera(a: Ajustes, muestra: Cancion?, avisar: (String) -> Unit, volver: () -> Unit) {
    var g by rememberSaveable(stateSaver = guardaGusto) { mutableStateOf(a.gusto) }
    var salir by remember { mutableStateOf(false) }
    val cambio = g != a.gusto
    val cerrar = { if (cambio) salir = true else volver() }
    BackHandler(cambio) { salir = true }
    LaunchedEffect(a.fotoNueva) { a.fotoNueva?.let { g = g.copy(fondo = Fondo.FOTO, foto = it); a.fotoTomada() } }

    var parte by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Negro)) {
        Barra("A mi manera", cerrar) { BotonFuerte("Aplicar", Modifier.padding(end = 10.dp).height(40.dp), si = cambio) { a.aplicar(g); avisar("Listo, quedó a su manera"); volver() } }
        BoxWithConstraints(Modifier.weight(1f)) {
            // Con espacio de sobra la muestra va al lado; en un teléfono derecho, arriba y siempre a la vista.
            val acostado = maxWidth > maxHeight
            val panel: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Opciones(listOf("Fondo", "Color", "Reproductor", "Inicio"), parte) { parte = it }
                    key(parte) {
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                            when (parte) {
                                0 -> parteFondo(g, a.pedirFoto, muestra) { g = it }
                                1 -> parteColor(g) { g = it }
                                2 -> parteReproductor(g, muestra) { g = it }
                                else -> listOf(Grupo.INICIO, Grupo.CUADROS, Grupo.LISTAS).forEach { piezas(it, g) { n -> g = n } }
                            }
                            item { BotonSuave("Volver al diseño original", Modifier.padding(horizontal = Medida.grande, vertical = 20.dp).fillMaxWidth(), Icons.Rounded.RestartAlt, g != Gusto()) { g = Gusto() } }
                        }
                    }
                }
            }
            if (acostado) Row { Tema(g) { Muestra(muestra, Modifier.weight(.8f).fillMaxHeight().padding(bottom = 12.dp)) }; panel(Modifier.weight(1f)) }
            else Column { Tema(g) { Muestra(muestra, Modifier.height(minOf(this@BoxWithConstraints.maxHeight * .36f, 290.dp)).padding(bottom = 10.dp)) }; panel(Modifier.weight(1f)) }
        }
    }
    if (salir) Dialogo("¿Aplicar los cambios?", "Guardarlos", { a.aplicar(g); volver() }, { salir = false }, "Todavía no los ha guardado.", no = "Descartar", alNo = volver)
}

private fun LazyListScope.parteFondo(g: Gusto, pedirFoto: () -> Unit, c: Cancion?, poner: (Gusto) -> Unit) {
    item { Seccion("Qué se ve detrás") }
    item {
        Row(Modifier.padding(horizontal = Medida.grande)) {
            Fondo.entries.forEach { f ->
                Cuadro(f.nombre, f == g.fondo, { if (f == Fondo.FOTO && g.foto.isEmpty()) pedirFoto() else poner(g.copy(fondo = f)) }, Modifier.weight(1f)) {
                    when (f) {
                        Fondo.LOBO -> Image(painterResource(R.drawable.lobo), null, Modifier.fillMaxSize().padding(6.dp))
                        Fondo.NEGRO -> Box(Modifier.fillMaxSize().background(Color.Black))
                        Fondo.FOTO -> foto(g.foto).let { b -> if (b != null) Image(remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(28.dp), AcentoClaro) }
                        Fondo.CARATULA -> if (c != null) Portada(c, Modifier.fillMaxSize()) else Icon(Icons.Rounded.Album, null, Modifier.size(28.dp), AcentoClaro)
                    }
                }
            }
        }
    }
    if (g.fondo == Fondo.FOTO) item { BotonSuave("Escoger otra foto", Modifier.padding(horizontal = Medida.grande, vertical = 12.dp), Icons.Rounded.Image, alTocar = pedirFoto) }
    if (g.fondo == Fondo.FOTO || g.fondo == Fondo.CARATULA) item {
        Tarjeta(Modifier.padding(top = 12.dp)) {
            Deslizador("Desenfoque", g.desenfoque) { poner(g.copy(desenfoque = it)) }
            Deslizador("Oscuridad", g.oscuro) { poner(g.copy(oscuro = it)) }
            Nota("Si la imagen es clara, la app la oscurece lo necesario para que las letras se lean.")
        }
    }
}

private fun LazyListScope.parteColor(g: Gusto, poner: (Gusto) -> Unit) {
    item { Seccion("Color") }
    item { Tarjeta { Colores(g.color) { poner(g.copy(color = it)) } } }
    item { Seccion("Tamaño de la letra") }
    item {
        Row(Modifier.padding(horizontal = Medida.grande)) {
            tamanos.forEach { (nombre, t) -> Cuadro(nombre, g.tamano == t, { poner(g.copy(tamano = t)) }, Modifier.weight(1f)) { Text("Aa", color = Blanco, style = MaterialTheme.typography.titleLarge.copy(fontSize = (24 * t).sp)) } }
        }
    }
}

private fun LazyListScope.parteReproductor(g: Gusto, c: Cancion?, poner: (Gusto) -> Unit) {
    item { Seccion("Forma de la carátula") }
    item {
        Row(Modifier.padding(horizontal = Medida.grande)) {
            listOf("Redonda" to CircleShape, "Cuadrada" to Forma.portada).forEachIndexed { i, (nombre, forma) ->
                Cuadro(nombre, g.redonda == (i == 0), { poner(g.copy(redonda = i == 0)) }, Modifier.width(104.dp)) { Box(Modifier.size(54.dp).background(Acento, forma)) }
            }
        }
    }
    if (g.redonda) {
        item { Interruptor("Que gire mientras suena", g.gira) { poner(g.copy(gira = it)) } }
        item { Seccion("Efecto con la música") }
        item { Efectos(g.efecto, colorEfecto(c)) { poner(g.copy(efecto = it)) } }
    }
    piezas(Grupo.BOTONES, g, poner)
}

private fun LazyListScope.piezas(grupo: Grupo, g: Gusto, poner: (Gusto) -> Unit) {
    item { Seccion(grupo.nombre) }
    val todas = g.de(grupo)
    items(todas, { it.name }) { p -> FilaPieza(p, p in g, grupo != Grupo.BOTONES, todas.first() == p, todas.last() == p, Modifier.animateItem(), { poner(g.mover(p, it)) }) { poner(g.alternar(p)) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Colores(actual: Int, elegir: (Int) -> Unit) = Column(Modifier.padding(horizontal = Medida.grande, vertical = 4.dp)) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(actual, it) }
    var tono by remember { mutableFloatStateOf(hsv[0]) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        colores.forEach { (nombre, c) ->
            val si = c == actual
            Box(
                Modifier.size(48.dp).selectable(si, role = Role.RadioButton) { android.graphics.Color.colorToHSV(c, hsv); tono = hsv[0]; elegir(c) }.border(2.dp, if (si) Blanco else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(Color(c)).semantics { contentDescription = nombre },
                Alignment.Center,
            ) { if (si) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), Color(encima(c))) }
        }
    }
    Text(colores.firstOrNull { it.second == actual }?.first ?: "Color suyo", Modifier.padding(top = 14.dp), Blanco, style = MaterialTheme.typography.labelLarge)
    // Aquí los colores sí tienen función: son la regla para escoger uno propio.
    Barrita(tono, { tono = it; elegir(android.graphics.Color.HSVToColor(floatArrayOf(it, .75f, 1f))) }, Modifier.fillMaxWidth().semantics { contentDescription = "Otro color" }, 0f..359f) {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360, .75f, 1f) })))
    }
}

@Composable
private fun FilaPieza(p: Pieza, visible: Boolean, mueve: Boolean, primera: Boolean, ultima: Boolean, modifier: Modifier, mover: (Int) -> Unit, alternar: () -> Unit) = Row(modifier.fillMaxWidth().padding(end = if (mueve) 4.dp else Medida.borde), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).heightIn(min = 52.dp).toggleable(visible, role = Role.Switch) { alternar() }.padding(start = Medida.borde), verticalAlignment = Alignment.CenterVertically) {
        Icon(icono(p), null, Modifier.padding(end = 14.dp).size(22.dp), if (visible) AcentoClaro else Gris)
        Text(p.nombre, Modifier.weight(1f), if (visible) Blanco else Gris, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Palanca(visible)
    }
    if (mueve) {
        IconButton({ mover(-1) }, enabled = !primera) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir ${p.nombre}", tint = if (primera) Raya else Blanco) }
        IconButton({ mover(1) }, enabled = !ultima) { Icon(Icons.Rounded.KeyboardArrowDown, "Bajar ${p.nombre}", tint = if (ultima) Raya else Blanco) }
    }
}

private val muestraDeOnda by lazy { Onda.deMuestra() }

/** Cómo va quedando: el inicio a la izquierda y el reproductor a la derecha. */
@Composable
private fun Muestra(c: Cancion?, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(horizontal = Medida.borde).clearAndSetSemantics { contentDescription = "Así va quedando" }, Arrangement.spacedBy(12.dp)) {
    val g = LocalGusto.current
    val marco = Modifier.weight(1f).fillMaxHeight().clip(Forma.tarjeta).border(1.dp, Raya, Forma.tarjeta)
    @Composable fun bloque(m: Modifier) = Box(m.background(SuperficieAlta, RoundedCornerShape(6.dp)))
    Box(marco) {
        FondoApp(c, Modifier.fillMaxSize())
        Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).padding(12.dp), Arrangement.spacedBy(10.dp)) {
            g.visibles(Grupo.INICIO).forEach { p ->
                when (p) {
                    Pieza.PARA_USTED -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Para usted ahora", color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth().background(Superficie, RoundedCornerShape(8.dp)).padding(6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            if (c != null) Portada(c, Modifier.size(38.dp)) else bloque(Modifier.size(38.dp))
                            Box(Modifier.size(22.dp).background(Acento, CircleShape), Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(14.dp), SobreAcento) }
                        }
                    }
                    Pieza.CUADRICULA -> g.visibles(Grupo.CUADROS).take(4).chunked(2).forEach { par ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { par.forEach { Box(Modifier.weight(1f).height(28.dp).background(Superficie, RoundedCornerShape(6.dp)).padding(6.dp)) { Icon(icono(it), null, Modifier.size(16.dp), AcentoClaro) } } }
                    }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { g.visibles(Grupo.LISTAS).take(3).forEach { Box(Modifier.weight(1f).aspectRatio(1f).background(SuperficieAlta, RoundedCornerShape(6.dp)), Alignment.Center) { Icon(icono(it), null, Modifier.size(16.dp), AcentoClaro) } } }
                }
            }
        }
    }
    Box(marco) {
        FondoReproductor(c)
        Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            val conEfecto = g.redonda && g.efecto != Efecto.NINGUNO
            val color = colorEfecto(c)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                val lado = minOf(maxWidth, maxHeight)
                if (conEfecto) Canvas(Modifier.size(lado)) { dibujar(g.efecto, muestraDeOnda, color) }
                if (c != null) Portada(c, Modifier.size(if (conEfecto) lado * PARTE_CARATULA else lado), redonda = g.redonda, lado = 320, forma = Forma.portadaGrande)
            }
            Text(c?.titulo ?: "Su canción", Modifier.fillMaxWidth(), Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shuffle, null, Modifier.size(16.dp), if (Pieza.ALEATORIO in g) Blanco else Color.Transparent)
                Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(22.dp), Blanco)
                Box(Modifier.size(36.dp).background(Acento, CircleShape), Alignment.Center) { Icon(Icons.Rounded.Pause, null, Modifier.size(20.dp), SobreAcento) }
                Icon(Icons.Rounded.SkipNext, null, Modifier.size(22.dp), Blanco)
                Icon(Icons.Rounded.Repeat, null, Modifier.size(16.dp), if (Pieza.REPETIR in g) Blanco else Color.Transparent)
            }
        }
    }
}
