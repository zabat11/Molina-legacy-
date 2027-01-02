package co.molinalegacy.musica

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

internal val portadas = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
    override fun sizeOf(k: String, b: Bitmap) = b.allocationByteCount
}
private const val CHICA = 160
private val sinPortada = java.util.Collections.synchronizedSet(HashSet<Long>())

/** La miniatura que Android tiene lista. */
private fun miniatura(ctx: Context, c: Cancion, lado: Int): Bitmap? =
    runCatching { ctx.contentResolver.loadThumbnail(c.uri, Size(lado, lado), null) }.getOrNull()

/** La imagen original que viene dentro del MP3. */
private fun incrustada(ctx: Context, c: Cancion, lado: Int): Bitmap? = runCatching {
    val m = MediaMetadataRetriever()
    try { m.setDataSource(ctx, c.uri); m.embeddedPicture } finally { m.release() }
}.getOrNull()?.let { achicar(it, lado) }

/** Abre la imagen con su lado corto en [lado], sin agrandarla; null si está dañada. */
internal fun achicar(imagen: ByteArray, lado: Int): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(imagen))) { d, info, _ ->
        val parte = lado.toFloat() / minOf(info.size.width, info.size.height)
        if (parte < 1) d.setTargetSize((info.size.width * parte).toInt().coerceAtLeast(1), (info.size.height * parte).toInt().coerceAtLeast(1))
    }
}.getOrNull()

/** En grande manda la original; si no se puede, cualquier tamaño que haya antes que dejar el hueco. */
internal fun buscarPortada(lado: Int, incrustada: (Int) -> Bitmap?, miniatura: (Int) -> Bitmap?): Bitmap? =
    if (lado <= CHICA) miniatura(lado) ?: incrustada(lado)
    else incrustada(lado) ?: listOf(lado, 320, CHICA).distinct().firstNotNullOfOrNull(miniatura)

@Composable
fun caratula(c: Cancion, lado: Int): Bitmap? {
    val ctx = LocalContext.current
    val llave = "${c.id}/$lado"
    fun lista() = portadas.get(llave) ?: portadas.get("${c.id}/$CHICA") // la chica, mientras llega la grande
    val b by produceState(lista(), llave) {
        value = lista()
        if (portadas.get(llave) == null && (lado > CHICA || c.id !in sinPortada)) {
            val hallada = withContext(Dispatchers.IO) { buscarPortada(lado, { incrustada(ctx, c, it) }, { miniatura(ctx, c, it) }) }
            if (hallada != null) { portadas.put(llave, hallada); value = hallada } else if (lado <= CHICA) sinPortada.add(c.id)
        }
    }
    return b
}

@Composable
private fun portada(c: Cancion, lado: Int): ImageBitmap? { val b = caratula(c, lado); return remember(b) { b?.asImageBitmap() } }

@Composable
fun Portada(c: Cancion, modifier: Modifier, redonda: Boolean = false, lado: Int = 160) {
    val b = portada(c, lado)
    val forma = if (redonda) CircleShape else RoundedCornerShape(8.dp)
    Box(modifier.clip(forma).background(Brush.linearGradient(listOf(lerp(Color.Black, Acento, .34f), lerp(Color.Black, Acento, .12f)))), Alignment.Center) {
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (c.voz) Icons.Filled.Mic else Icons.Filled.MusicNote, null, Modifier.fillMaxSize(.46f), Acento)
    }
}

/** Posición de la canción, refrescada solo mientras la pantalla se ve. */
@Composable
private fun posicion(mando: Mando): Long {
    var p by remember { mutableLongStateOf(mando.posicion) }
    val vida = LocalLifecycleOwner.current
    val s = mando.sonando
    LaunchedEffect(s, vida) {
        vida.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do { p = mando.posicion; delay(500) } while (true)
        }
    }
    return p
}

@Composable
fun MiniReproductor(c: Cancion, mando: Mando, abrir: () -> Unit, cola: () -> Unit) {
    val p = posicion(mando)
    Column(Modifier.fillMaxWidth().background(Color.Black).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Raya)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(if (c.duracion > 0) (p.toFloat() / c.duracion).coerceIn(0f, 1f) else 0f).background(Acento))
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = abrir).pointerInput(Unit) {
                var x = 0f
                detectHorizontalDragGestures({ x = 0f }, { if (x < -80.dp.toPx()) mando.siguiente() else if (x > 80.dp.toPx()) mando.anterior() }) { _, d -> x += d }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portada(c, Modifier.padding(8.dp).size(52.dp))
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(c.titulo, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(c.artista, color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Boton(if (mando.sonando.suena) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (mando.sonando.suena) "Pausar" else "Reproducir", Color.White, 32) { mando.alternar() }
            Boton(Icons.Filled.SkipNext, "Siguiente", Color.White, 28) { mando.siguiente() }
            Boton(Icons.AutoMirrored.Filled.QueueMusic, "Ver la cola", cola)
        }
    }
}

/** La foto o el negro que usted escogió; si no, la carátula bien difuminada. */
@Composable
fun FondoReproductor(c: Cancion?) {
    val fondo = LocalGusto.current.fondo
    if (fondo == Fondo.FOTO || fondo == Fondo.NEGRO) { FondoApp(c, Modifier.fillMaxSize()); return }
    val b = c?.let { portada(it, 160) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (b != null) Image(b, null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop, alpha = .75f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xB3000000), Color(0x66000000), lerp(Color.Black, Acento, .17f).copy(alpha = .8f)))))
    }
}

/** Sale de la carátula, como el fondo; si es gris o no hay, el color de la app. */
@Composable
fun colorEfecto(c: Cancion?): Color {
    val b = c?.let { caratula(it, 160) }
    val propio = AcentoClaro
    return remember(b, propio) { runCatching { colorVivo(b) }.getOrNull()?.let { Color(legible(it, 4.5)) } ?: propio }
}

/** Vuelta lenta, como un disco. Se queda donde va al pausar y arranca derecha con cada canción. */
@Composable
private fun giro(gira: Boolean, id: Long): FloatState {
    val angulo = remember(id) { mutableFloatStateOf(0f) }
    LaunchedEffect(gira, angulo) {
        var antes = -1L
        while (gira) withInfiniteAnimationFrameMillis { t -> if (antes >= 0) angulo.floatValue = (angulo.floatValue + (t - antes) * .015f) % 360; antes = t }
    }
    return angulo
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReproductorGrande(c: Cancion, favorita: Boolean, mando: Mando, cerrar: () -> Unit, cola: () -> Unit, corazon: () -> Unit, opciones: () -> Unit, aplicar: (Gusto) -> Unit, sonido: () -> Unit, dormir: () -> Unit) {
    val p = posicion(mando)
    val s = mando.sonando
    val g = LocalGusto.current
    val aro = AcentoClaro
    var escoger by rememberSaveable { mutableStateOf(false) }
    val conEfecto = g.redonda && g.efecto != Efecto.NINGUNO
    val (onda, tic) = ondaViva(s.suena, conEfecto)
    val colorRueda = colorEfecto(c)
    var arrastre by remember(c.id) { mutableStateOf<Float?>(null) }
    val avance = if (c.duracion > 0) (p.toFloat() / c.duracion).coerceIn(0f, 1f) else 0f
    Box(
        Modifier.fillMaxSize().clickable(enabled = false) {}.pointerInput(Unit) {
            var y = 0f
            detectVerticalDragGestures({ y = 0f }, { if (y > 120.dp.toPx()) cerrar() }) { _, d -> y += d }
        },
    ) {
        FondoReproductor(c)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Boton(Icons.Filled.KeyboardArrowDown, "Cerrar", cerrar)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(c.titulo, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                    Text(c.artista, color = Color(0xFFCBC6D6), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                Boton(Icons.Filled.Equalizer, "Sonido", sonido)
                Boton(Icons.AutoMirrored.Filled.QueueMusic, "Ver la cola", cola)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                val lado = if (conEfecto) minOf(maxWidth, maxHeight) else minOf(maxWidth * .84f, maxHeight * .92f)
                if (conEfecto) Canvas(Modifier.size(lado)) { tic.longValue; dibujar(g.efecto, onda, colorRueda) }
                else if (g.redonda) Canvas(Modifier.size(lado)) {
                    drawCircle(Color(0x33FFFFFF), style = Stroke(3.dp.toPx()))
                    drawArc(aro, -90f, 360f * (arrastre ?: avance), false, style = Stroke(3.dp.toPx()))
                }
                val giro = giro(g.redonda && g.gira && s.suena, c.id)
                Portada(
                    c,
                    Modifier.size(if (conEfecto) lado * PARTE_CARATULA else if (g.redonda) lado - 22.dp else lado).graphicsLayer {
                        rotationZ = if (g.redonda) giro.floatValue else 0f
                        if (conEfecto && g.efecto == Efecto.LATIDO) { tic.longValue; scaleX = 1 + .03f * onda.golpe; scaleY = scaleX }
                    },
                    redonda = g.redonda, lado = 720,
                )
            }
            // Se prueban aquí mismo, con la canción que suena.
            AnimatedVisibility(escoger) { Opciones(Efecto.entries.map { it.nombre }, if (g.redonda) g.efecto.ordinal else 0) { i -> Efecto.entries[i].let { aplicar(g.copy(efecto = it, redonda = g.redonda || it != Efecto.NINGUNO)) } } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!c.voz && Pieza.CORAZON in g) Boton(if (favorita) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (favorita) "Quitar de favoritas" else "Marcar favorita", if (favorita) AcentoClaro else Color.White, alTocar = corazon)
                if (Pieza.EFECTOS in g) Boton(Icons.Filled.GraphicEq, "Efectos de la rueda", if (escoger) AcentoClaro else Color.White) { escoger = !escoger }
                Spacer(Modifier.weight(1f))
                if (Pieza.SALTOS in g) {
                    Boton(Icons.Filled.Replay10, "Atrás 10 segundos") { mando.ir((mando.posicion - 10_000).coerceAtLeast(0)) }
                    Boton(Icons.Filled.Forward10, "Adelante 10 segundos") { mando.ir((mando.posicion + 10_000).coerceAtMost((c.duracion - 1000).coerceAtLeast(0))) }
                    Spacer(Modifier.weight(1f))
                }
                faltaParaDormir(s.dormir)?.let { Text(it, color = AcentoClaro, maxLines = 1, style = MaterialTheme.typography.bodyMedium) }
                if (Pieza.DORMIR in g || s.dormir != 0L) Boton(Icons.Filled.Bedtime, "Temporizador", if (s.dormir != 0L) AcentoClaro else Color.White, alTocar = dormir)
                if (!c.voz) Boton(Icons.Filled.MoreVert, "Opciones", opciones)
            }
            Slider(
                arrastre ?: avance, { arrastre = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                onValueChangeFinished = { arrastre?.let { mando.ir((it * c.duracion).toLong()) }; arrastre = null },
                thumb = { Box(Modifier.size(18.dp).background(Color.White, CircleShape)) },
                track = { e ->
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x40FFFFFF))) {
                        Box(Modifier.fillMaxWidth(e.value).fillMaxHeight().background(Acento))
                    }
                },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) {
                Text(tiempo(arrastre?.let { (it * c.duracion).toLong() } ?: p), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Text(tiempo(c.duracion), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (Pieza.ALEATORIO !in g) Spacer(Modifier.size(48.dp)) else Boton(Icons.Filled.Shuffle, if (s.aleatorio) "Quitar aleatorio" else "Aleatorio", if (s.aleatorio) AcentoClaro else Color(0x99FFFFFF)) { mando.aleatorio() }
                Boton(Icons.Filled.SkipPrevious, "Anterior", Color.White, 40) { mando.anterior() }
                Box(Modifier.size(72.dp).clip(CircleShape).background(Acento).clickable { mando.alternar() }, Alignment.Center) {
                    Icon(if (s.suena) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (s.suena) "Pausar" else "Reproducir", Modifier.size(42.dp), SobreAcento)
                }
                Boton(Icons.Filled.SkipNext, "Siguiente", Color.White, 40) { mando.siguiente() }
                if (Pieza.REPETIR !in g) Spacer(Modifier.size(48.dp)) else Boton(
                    if (s.repetir == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    when (s.repetir) { Player.REPEAT_MODE_ONE -> "Repite esta canción"; Player.REPEAT_MODE_ALL -> "Repite todo"; else -> "Repetir" },
                    if (s.repetir == Player.REPEAT_MODE_OFF) Color(0x99FFFFFF) else AcentoClaro,
                ) { mando.repetir() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaCola(col: Coleccion, mando: Mando, cerrar: () -> Unit) {
    var cambio by remember { mutableIntStateOf(0) }
    LaunchedEffect(cambio) { if (cambio > 0) { delay(150); cambio = -cambio } }
    val cola = remember(mando.sonando, cambio) { mando.cola() }
    ModalBottomSheet(cerrar, containerColor = Panel) {
        Text("A continuación", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Color.White, style = MaterialTheme.typography.titleLarge)
        if (cola.isEmpty()) Text("No hay más canciones en la cola.", Modifier.padding(20.dp).padding(bottom = 24.dp), Gris, style = MaterialTheme.typography.bodyLarge)
        LazyColumn {
            itemsIndexed(cola) { _, (i, id) ->
                col.id(id)?.let { c ->
                    FilaCancion(c, c.artista, false, null, { Boton(Icons.Filled.Close, "Quitar de la cola") { mando.quitarDeCola(i); cambio = kotlin.math.abs(cambio) + 1 } }) { mando.irACola(i); cerrar() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaOpciones(c: Cancion, enLista: Long?, favorita: Boolean, vetada: Boolean, listas: List<Lista>, mando: Mando, editar: Editar, corazon: () -> Unit, vetar: (Boolean) -> Unit, avisar: (String) -> Unit, corregir: (() -> Unit)?, verArtista: () -> Unit, cerrar: () -> Unit) {
    var elegir by remember { mutableStateOf(false) }
    var crear by remember { mutableStateOf(false) }
    if (crear) { PedirNombre("Nueva lista", "", cerrar) { n -> editar { agregar(crearLista(n), listOf(c.clave)) }; avisar("Agregada a «${n.trim()}»") }; return }
    ModalBottomSheet(cerrar, containerColor = Panel) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Portada(c, Modifier.size(52.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(c.titulo, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text("${c.artista}  ·  ${c.album}", color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (elegir) {
                Opcion(Icons.Filled.Add, "Nueva lista") { crear = true }
                listas.forEach { l ->
                    val ya = c.clave in l.claves
                    Opcion(if (ya) Icons.Filled.Check else Icons.AutoMirrored.Filled.QueueMusic, if (ya) "${l.nombre} (ya está)" else l.nombre) {
                        if (!ya) { editar { agregar(l.id, listOf(c.clave)) }; avisar("Agregada a «${l.nombre}»") }
                        cerrar()
                    }
                }
            } else {
                Opcion(Icons.Filled.SkipNext, "Que suene después de esta") { mando.ponerDeSiguiente(listOf(c)); avisar("Suena después de esta"); cerrar() }
                Opcion(Icons.AutoMirrored.Filled.QueueMusic, "Poner al final de la cola") { mando.alFinal(listOf(c)); avisar("Agregada al final de la cola"); cerrar() }
                Opcion(if (favorita) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (favorita) "Quitar de favoritas" else "Marcar favorita") { corazon(); cerrar() }
                Opcion(Icons.AutoMirrored.Filled.PlaylistAdd, "Agregar a una lista") { elegir = true }
                Opcion(if (vetada) Icons.Filled.CheckCircleOutline else Icons.Filled.Block, if (vetada) "Volver a sugerírmela" else "No me la sugiera") {
                    vetar(!vetada); avisar(if (vetada) "Puede volver a salir en las sugerencias" else "No saldrá más en las sugerencias"); cerrar()
                }
                if (enLista != null) Opcion(Icons.Filled.RemoveCircleOutline, "Quitar de esta lista") { editar { quitar(enLista, listOf(c.clave)) }; cerrar() }
                if (corregir != null) Opcion(Icons.Filled.Edit, "Corregir nombre") { corregir(); cerrar() }
                val ctx = LocalContext.current
                Opcion(Icons.Filled.Share, "Compartir") { compartir(ctx, listOf(c)); cerrar() }
                Opcion(Icons.Filled.Person, "Ver más de ${c.artista}") { verArtista(); cerrar() }
            }
        }
    }
}

@Composable
fun Opcion(icono: ImageVector, texto: String, alTocar: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = alTocar).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, null, Modifier.size(24.dp), AcentoClaro)
        Text(texto, Modifier.padding(start = 20.dp), Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
    }
