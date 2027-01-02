package co.molinalegacy.musica

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    Box(modifier.background(Color.Black).clipToBounds(), Alignment.Center) {
        if (g.fondo == Fondo.NEGRO) return@Box
        if (imagen == null) { Image(painterResource(R.drawable.lobo), null, Modifier.fillMaxWidth(.72f).widthIn(max = 420.dp), alpha = .55f); return@Box } // tenue para que se lea la lista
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

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Barra("A mi manera", cerrar) { TextButton({ a.aplicar(g); avisar("Listo, quedó a su manera"); volver() }, enabled = cambio) { Text("Aplicar", color = if (cambio) AcentoClaro else Gris) } }
        Tema(g) { Muestra(muestra) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { Seccion("Fondo") }
            item {
                Opciones(Fondo.entries.map { it.nombre }, g.fondo.ordinal) { i ->
                    val f = Fondo.entries[i]
                    if (f == Fondo.FOTO && g.foto.isEmpty()) a.pedirFoto() else g = g.copy(fondo = f)
                }
            }
            if (g.fondo == Fondo.FOTO) item { TextButton(a.pedirFoto, Modifier.padding(horizontal = 12.dp)) { Icon(Icons.Filled.Image, null, Modifier.size(20.dp), AcentoClaro); Text("Escoger otra foto", Modifier.padding(start = 8.dp), AcentoClaro) } }
            if (g.fondo == Fondo.FOTO || g.fondo == Fondo.CARATULA) {
                item { Deslizador("Desenfoque", g.desenfoque) { g = g.copy(desenfoque = it) } }
                item { Deslizador("Oscuridad", g.oscuro) { g = g.copy(oscuro = it) } }
                item { Text("Si la imagen es clara, la app la oscurece lo necesario para que las letras se lean.", Modifier.padding(horizontal = 20.dp), Gris, style = MaterialTheme.typography.bodySmall) }
            }
            item { Seccion("Color") }
            item { Colores(g.color) { g = g.copy(color = it) } }
            item { Seccion("Tamaño de la letra") }
            item { Opciones(tamanos.map { it.first }, tamanos.indexOfFirst { it.second == g.tamano }) { g = g.copy(tamano = tamanos[it].second) } }
            item { Seccion("Carátula del reproductor") }
            item { Opciones(listOf("Redonda", "Cuadrada"), if (g.redonda) 0 else 1) { g = g.copy(redonda = it == 0) } }
            if (g.redonda) {
                item { Interruptor("Que gire mientras suena", g.gira) { g = g.copy(gira = it) } }
                item { Seccion("Efecto con la música") }
                item { Opciones(Efecto.entries.map { it.nombre }, g.efecto.ordinal) { g = g.copy(efecto = Efecto.entries[it]) } }
            }
            Grupo.entries.forEach { grupo ->
                item { Seccion(grupo.nombre) }
                val piezas = g.de(grupo)
                items(piezas, { it.name }) { p -> FilaPieza(p, p in g, grupo != Grupo.BOTONES, piezas.first() == p, piezas.last() == p, Modifier.animateItem(), { g = g.mover(p, it) }) { g = g.alternar(p) } }
            }
            item {
                OutlinedButton({ g = Gusto() }, Modifier.padding(20.dp).fillMaxWidth(), enabled = g != Gusto()) { Text("Volver al diseño original") }
            }
        }
    }
    if (salir) AlertDialog(
        { salir = false }, title = { Text("¿Aplicar los cambios?") }, text = { Text("Todavía no los ha guardado.") },
        confirmButton = { TextButton({ a.aplicar(g); volver() }) { Text("Guardarlos", color = AcentoClaro) } },
        dismissButton = { TextButton(volver) { Text("Descartar", color = Gris) } },
    )
}

@Composable
fun Seccion(t: String) = Text(t, Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp, end = 20.dp), Color.White, style = MaterialTheme.typography.titleMedium)

@Composable
fun Opciones(nombres: List<String>, cual: Int, elegir: (Int) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
    nombres.forEachIndexed { i, n ->
        FilterChip(i == cual, { elegir(i) }, { Text(n) }, colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = Acento, selectedLabelColor = SobreAcento))
    }
}

@Composable
fun Deslizador(que: String, valor: Float, cambiar: (Float) -> Unit) = Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(que, Modifier.width(104.dp), Color.White, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
    Slider(valor, cambiar, Modifier.weight(1f).semantics { contentDescription = que })
}

@Composable
fun Interruptor(que: String, si: Boolean, cambiar: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(si, role = Role.Switch, onValueChange = cambiar).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(que, Modifier.weight(1f), Color.White, style = MaterialTheme.typography.bodyLarge)
    Switch(si, null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Colores(actual: Int, elegir: (Int) -> Unit) = Column(Modifier.padding(horizontal = 20.dp)) {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(actual, it) }
    var tono by remember { mutableFloatStateOf(hsv[0]) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        colores.forEach { (nombre, c) ->
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color(c)).selectable(c == actual, role = Role.RadioButton) { android.graphics.Color.colorToHSV(c, hsv); tono = hsv[0]; elegir(c) }.semantics { contentDescription = nombre },
                Alignment.Center,
            ) { if (c == actual) Icon(Icons.Filled.Check, null, tint = Color(encima(c))) }
        }
    }
    Text(colores.firstOrNull { it.second == actual }?.first ?: "Color suyo", Modifier.padding(top = 12.dp), Gris, style = MaterialTheme.typography.bodyMedium)
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360, .75f, 1f) })))
        Slider(
            tono, { tono = it; elegir(android.graphics.Color.HSVToColor(floatArrayOf(it, .75f, 1f))) }, Modifier.fillMaxWidth().semantics { contentDescription = "Otro color" }, valueRange = 0f..359f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
        )
    }
}

@Composable
private fun FilaPieza(p: Pieza, visible: Boolean, mueve: Boolean, primera: Boolean, ultima: Boolean, modifier: Modifier, mover: (Int) -> Unit, alternar: () -> Unit) = Row(modifier.fillMaxWidth().padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).heightIn(min = 52.dp).toggleable(visible, role = Role.Switch) { alternar() }.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(p.nombre, Modifier.weight(1f), if (visible) Color.White else Gris, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Switch(visible, null)
    }
    if (mueve) {
        IconButton({ mover(-1) }, enabled = !primera) { Icon(Icons.Filled.KeyboardArrowUp, "Subir ${p.nombre}", tint = if (primera) Raya else Color.White) }
        IconButton({ mover(1) }, enabled = !ultima) { Icon(Icons.Filled.KeyboardArrowDown, "Bajar ${p.nombre}", tint = if (ultima) Raya else Color.White) }
    }
}

private val muestraDeOnda by lazy { Onda.deMuestra() }

/** Cómo va quedando: el inicio a la izquierda y el reproductor a la derecha. */
@Composable
private fun Muestra(c: Cancion?) = Row(Modifier.fillMaxWidth().height(232.dp).padding(horizontal = 20.dp).clearAndSetSemantics { contentDescription = "Así va quedando" }, Arrangement.spacedBy(12.dp)) {
    val g = LocalGusto.current
    val marco = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).border(1.dp, Color(0xFF3A3644), RoundedCornerShape(16.dp))
    Box(marco) {
        FondoApp(c, Modifier.fillMaxSize())
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
            g.visibles(Grupo.INICIO).forEach { p ->
                when (p) {
                    Pieza.PARA_USTED -> Column {
                        Text("Para usted ahora", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(6.dp)) { repeat(3) { Box(Modifier.size(34.dp).background(Acento.copy(alpha = .35f), RoundedCornerShape(6.dp))) } }
                    }
                    Pieza.CUADRICULA -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround) {
                        g.visibles(Grupo.CUADROS).take(3).forEach { Icon(icono(it), null, Modifier.size(26.dp), Acento) }
                    }
                    else -> g.visibles(Grupo.LISTAS).take(2).forEach {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icono(it), null, Modifier.size(18.dp), Color.White)
                            Text(it.nombre, Modifier.padding(start = 8.dp), Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
    Box(marco) {
        FondoReproductor(c)
        Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
            Text(c?.titulo ?: "Su canción", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            val forma = if (g.redonda) CircleShape else RoundedCornerShape(10.dp)
            val conEfecto = g.redonda && g.efecto != Efecto.NINGUNO
            val color = colorEfecto(c)
            Box(Modifier.size(124.dp), Alignment.Center) {
                if (conEfecto) Canvas(Modifier.fillMaxSize()) { dibujar(g.efecto, muestraDeOnda, color) }
                Box(Modifier.size(if (conEfecto) 124.dp * PARTE_CARATULA else 104.dp).clip(forma).then(if (conEfecto) Modifier else Modifier.border(2.dp, AcentoClaro, forma))) { if (c != null) Portada(c, Modifier.fillMaxSize(), redonda = g.redonda, lado = 320) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp), if (Pieza.ALEATORIO in g) AcentoClaro else Color.Transparent)
                Icon(Icons.Filled.SkipPrevious, null, Modifier.size(24.dp), Color.White)
                Box(Modifier.size(40.dp).background(Acento, CircleShape), Alignment.Center) { Icon(Icons.Filled.Pause, null, tint = SobreAcento) }
                Icon(Icons.Filled.SkipNext, null, Modifier.size(24.dp), Color.White)
                Icon(Icons.Filled.Repeat, null, Modifier.size(18.dp), if (Pieza.REPETIR in g) Color.White else Color.Transparent)
            }
        }
    }
}
