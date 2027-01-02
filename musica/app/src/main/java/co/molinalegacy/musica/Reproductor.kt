package co.molinalegacy.musica

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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

/** La carátula chica, sin pantalla de por medio: la que ya esté a la mano o la que traiga la canción. */
internal fun portadaChica(ctx: Context, c: Cancion): Bitmap? =
    portadas.get("${c.id}/$CHICA") ?: if (c.id in sinPortada) null else buscarPortada(CHICA, { incrustada(ctx, c, it) }, { miniatura(ctx, c, it) }).also { if (it != null) portadas.put("${c.id}/$CHICA", it) else sinPortada.add(c.id) }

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
fun Portada(c: Cancion, modifier: Modifier, redonda: Boolean = false, lado: Int = 160, forma: Shape = Forma.portada) {
    val b = portada(c, lado)
    Box(modifier.clip(if (redonda) CircleShape else forma).background(lerp(Superficie, Acento, .2f)), Alignment.Center) {
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icono(if (c.voz) Dibujos.Voz else Dibujos.Cancion, null, Modifier.fillMaxSize(.44f), Blanco, Acento)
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
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp).padding(top = 4.dp, bottom = 8.dp).clip(Forma.tarjeta).background(SuperficieAlta)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir el reproductor", onClick = abrir).pointerInput(Unit) {
                var x = 0f
                detectHorizontalDragGestures({ x = 0f }, { if (x < -80.dp.toPx()) mando.siguiente() else if (x > 80.dp.toPx()) mando.anterior() }) { _, d -> x += d }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portada(c, Modifier.padding(8.dp).size(46.dp))
            Column(Modifier.weight(1f).padding(start = 4.dp, end = 8.dp)) {
                Text(c.titulo, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(c.artista, color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            Boton(Dibujos.Lista, "Ver la cola", Gris, alTocar = cola)
            Boton(if (mando.sonando.suena) Dibujos.Pausa else Dibujos.Tocar, if (mando.sonando.suena) "Pausar" else "Reproducir", Blanco, 32) { mando.alternar() }
            Boton(Dibujos.Siguiente, "Siguiente", Blanco, 28) { mando.siguiente() }
        }
        Box(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(2.dp).clip(CircleShape).background(Color(0x26FFFFFF))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(if (c.duracion > 0) (p.toFloat() / c.duracion).coerceIn(0f, 1f) else 0f).background(Acento))
        }
    }
}

/** La pintura líquida; si la apagó, la foto o el negro que usted escogió, o la carátula bien difuminada. */
@Composable
fun FondoReproductor(c: Cancion?, suena: Boolean = false) {
    if (LocalGusto.current.pintura) PinturaLiquida(c, suena) { FondoQuieto(c) } else FondoQuieto(c)
}

@Composable
private fun FondoQuieto(c: Cancion?) {
    val fondo = LocalGusto.current.fondo
    if (fondo == Fondo.FOTO || fondo == Fondo.NEGRO) { FondoApp(c, Modifier.fillMaxSize()); return }
    val b = c?.let { portada(it, 160) }
    Box(Modifier.fillMaxSize().background(Negro)) {
        if (b != null) { Image(b, null, Modifier.fillMaxSize().blur(90.dp), contentScale = ContentScale.Crop, alpha = .8f); Box(Modifier.fillMaxSize().background(Negro.copy(alpha = .58f))) }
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

/** Gris que se lee también encima de una carátula difuminada. */
private val Suave = Color(0xCCFFFFFF)

@Composable
fun ReproductorGrande(c: Cancion, favorita: Boolean, mando: Mando, cerrar: () -> Unit, cola: () -> Unit, corazon: () -> Unit, opciones: () -> Unit, aplicar: (Gusto) -> Unit, sonido: () -> Unit, dormir: () -> Unit) {
    val g = LocalGusto.current
    var escoger by rememberSaveable { mutableStateOf(false) }
    val p = posicion(mando)
    var arrastre by remember(c.id) { mutableStateOf<Float?>(null) }
    val avance = arrastre ?: if (c.duracion > 0) (p.toFloat() / c.duracion).coerceIn(0f, 1f) else 0f
    Box(
        Modifier.fillMaxSize().clickable(enabled = false) {}.pointerInput(Unit) {
            var y = 0f
            detectVerticalDragGestures({ y = 0f }, { if (y > 120.dp.toPx()) cerrar() }) { _, d -> y += d }
        },
    ) {
        FondoReproductor(c, mando.sonando.suena)
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val acostado = maxWidth > maxHeight
            val mandos: @Composable (Modifier) -> Unit = { m ->
                Column(m.widthIn(max = 560.dp)) {
                    AnimatedVisibility(escoger) { Efectos(if (g.redonda) g.efecto else Efecto.NINGUNO, colorEfecto(c)) { aplicar(g.copy(efecto = it, redonda = g.redonda || it != Efecto.NINGUNO)) } }
                    Nombre(c, favorita, corazon)
                    Avance(c, avance, { arrastre = it }) { arrastre?.let { mando.ir((it * c.duracion).toLong()) }; arrastre = null }
                    Principales(mando)
                    Herramientas(c, mando, escoger, { escoger = !escoger }, dormir, sonido, cola)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Boton(Dibujos.Bajar, "Cerrar", Blanco, 30, alTocar = cerrar)
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Está sonando", color = Suave, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                        if (!c.voz && c.album != ALBUM_DESCONOCIDO) Text(c.album, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                    if (c.voz) Spacer(Modifier.size(48.dp)) else Boton(Dibujos.Menu, "Opciones", opciones)
                }
                if (acostado) Row(Modifier.weight(1f).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Rueda(c, mando.sonando.suena, avance, Modifier.weight(.8f).fillMaxHeight())
                    Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Alignment.Center) { mandos(Modifier) }
                } else {
                    Rueda(c, mando.sonando.suena, avance, Modifier.weight(1f).fillMaxWidth())
                    mandos(Modifier.padding(bottom = 8.dp))
                }
            }
        }
    }
}

/** La carátula, como protagonista: con su efecto, con el aro del avance o cuadrada. */
@Composable
private fun Rueda(c: Cancion, suena: Boolean, avance: Float, modifier: Modifier) = BoxWithConstraints(modifier, Alignment.Center) {
    val g = LocalGusto.current
    val conEfecto = g.redonda && g.efecto != Efecto.NINGUNO
    val (onda, tic) = ondaViva(suena, conEfecto)
    val color = colorEfecto(c)
    val aro = AcentoClaro
    val lado = if (conEfecto) minOf(maxWidth, maxHeight) else minOf(maxWidth - Medida.borde * 2, maxHeight - 16.dp)
    if (conEfecto) Canvas(Modifier.size(lado)) { tic.longValue; dibujar(g.efecto, onda, color) }
    else if (g.redonda) Canvas(Modifier.size(lado)) {
        drawCircle(Color(0x33FFFFFF), size.minDimension / 2 - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
        val m = 2.dp.toPx()
        drawArc(aro, -90f, 360f * avance, false, androidx.compose.ui.geometry.Offset(m, m), androidx.compose.ui.geometry.Size(size.width - 2 * m, size.height - 2 * m), style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
    val giro = giro(g.redonda && g.gira && suena, c.id)
    // Al pausar se recoge un poquito, como quien toma aire.
    val aire by animateFloatAsState(if (suena || conEfecto) 1f else .94f, tween(350), label = "aire")
    Crossfade(c, Modifier.size(if (conEfecto) lado * PARTE_CARATULA else if (g.redonda) lado - 24.dp else lado).graphicsLayer {
        rotationZ = if (g.redonda) giro.floatValue else 0f
        scaleX = aire
        if (conEfecto && g.efecto == Efecto.LATIDO) { tic.longValue; scaleX = 1 + .03f * onda.golpe }
        scaleY = scaleX
    }, tween(300), label = "carátula") { Portada(it, Modifier.fillMaxSize(), redonda = g.redonda, lado = 720, forma = Forma.tarjeta) }
}

@Composable
private fun Nombre(c: Cancion, favorita: Boolean, corazon: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) {
        Text(c.titulo, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
        Text(c.artista, Modifier.padding(top = 2.dp), Suave, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
    }
    if (!c.voz && Pieza.CORAZON in LocalGusto.current) Boton(if (favorita) Dibujos.CorazonLleno else Dibujos.Corazon, if (favorita) "Quitar de favoritas" else "Marcar favorita", if (favorita) AcentoClaro else Blanco, 28, alTocar = corazon)
}

@Composable
private fun Avance(c: Cancion, avance: Float, mover: (Float) -> Unit, soltar: () -> Unit) = Column(Modifier.padding(horizontal = 24.dp)) {
    Barrita(avance, mover, Modifier.fillMaxWidth().semantics { contentDescription = "Avance de la canción" }, alSoltar = soltar)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(tiempo((avance * c.duracion).toLong()), color = Suave, style = MaterialTheme.typography.labelSmall)
        Text(tiempo(c.duracion), color = Suave, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Principales(mando: Mando) {
    val s = mando.sonando; val g = LocalGusto.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (Pieza.ALEATORIO !in g) Spacer(Modifier.size(48.dp)) else Boton(Dibujos.Aleatorio, if (s.aleatorio) "Quitar aleatorio" else "Aleatorio", if (s.aleatorio) AcentoClaro else Suave) { mando.aleatorio() }
        Boton(Dibujos.Anterior, "Anterior", Blanco, 42) { mando.anterior() }
        BotonRedondo(if (s.suena) Dibujos.Pausa else Dibujos.Tocar, if (s.suena) "Pausar" else "Reproducir", 72.dp) { mando.alternar() }
        Boton(Dibujos.Siguiente, "Siguiente", Blanco, 42) { mando.siguiente() }
        if (Pieza.REPETIR !in g) Spacer(Modifier.size(48.dp)) else Boton(
            if (s.repetir == Player.REPEAT_MODE_ONE) Dibujos.RepetirUna else Dibujos.Repetir,
            when (s.repetir) { Player.REPEAT_MODE_ONE -> "Repite esta canción"; Player.REPEAT_MODE_ALL -> "Repite todo"; else -> "Repetir" },
            if (s.repetir == Player.REPEAT_MODE_OFF) Suave else AcentoClaro,
        ) { mando.repetir() }
    }
}

@Composable
private fun Herramientas(c: Cancion, mando: Mando, escoger: Boolean, efectos: () -> Unit, dormir: () -> Unit, sonido: () -> Unit, cola: () -> Unit) {
    val g = LocalGusto.current; val hasta = mando.sonando.dormir
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (Pieza.EFECTOS in g) Boton(Dibujos.Efectos, "Efectos de la rueda", if (escoger) AcentoClaro else Suave, alTocar = efectos)
        if (Pieza.SALTOS in g) {
            Boton(Dibujos.Atras10, "Atrás 10 segundos", Suave) { mando.ir((mando.posicion - 10_000).coerceAtLeast(0)) }
            Boton(Dibujos.Adelante10, "Adelante 10 segundos", Suave) { mando.ir((mando.posicion + 10_000).coerceAtMost((c.duracion - 1000).coerceAtLeast(0))) }
        }
        if (Pieza.DORMIR in g || hasta != 0L) Row(verticalAlignment = Alignment.CenterVertically) {
            Boton(Dibujos.Luna, "Temporizador", if (hasta != 0L) AcentoClaro else Suave, alTocar = dormir)
            faltaParaDormir(hasta)?.let { Text(it, color = AcentoClaro, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
        }
        Boton(Dibujos.Sonido, "Sonido", Suave, alTocar = sonido)
        Boton(Dibujos.Lista, "Ver la cola", Suave, alTocar = cola)
    }
}

private val ondaDeMuestra by lazy { Onda.deMuestra() }

/** Los efectos, dibujados en chiquito para escogerlos viéndolos. */
@Composable
fun Efectos(actual: Efecto, color: Color, elegir: (Efecto) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Medida.grande, vertical = 4.dp)) {
    Efecto.entries.forEach { e ->
        Cuadro(e.nombre, e == actual, { elegir(e) }, Modifier.width(88.dp)) {
            if (e == Efecto.NINGUNO) Icono(Dibujos.NoSugerir, null, Modifier.size(26.dp), Gris)
            else { Canvas(Modifier.fillMaxSize().padding(5.dp)) { dibujar(e, ondaDeMuestra, color) }; Box(Modifier.fillMaxSize(PARTE_CARATULA * .86f).background(SuperficieAlta, CircleShape)) }
        }
    }
}

@Composable
fun HojaCola(col: Coleccion, mando: Mando, cerrar: () -> Unit) {
    var cambio by remember { mutableIntStateOf(0) }
    LaunchedEffect(cambio) { if (cambio > 0) { delay(150); cambio = -cambio } }
    val cola = remember(mando.sonando, cambio) { mando.cola() }
    Hoja(cerrar) {
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            mando.sonando.cancion?.let { c -> item { Titulo("Está sonando"); FilaCancion(c, c.artista, true, null, alTocar = cerrar) } }
            item { Titulo("A continuación", if (cola.isEmpty()) "No hay más canciones en la cola." else cuantas(cola.size), Modifier.padding(top = 12.dp, bottom = 4.dp)) }
            itemsIndexed(cola) { _, (i, id) ->
                col.id(id)?.let { c ->
                    FilaCancion(c, c.artista, false, null, { Boton(Dibujos.Cerrar, "Quitar de la cola", Gris) { mando.quitarDeCola(i); cambio = kotlin.math.abs(cambio) + 1 } }) { mando.irACola(i); cerrar() }
                }
            }
        }
    }
}

@Composable
fun HojaOpciones(c: Cancion, enLista: Long?, favorita: Boolean, vetada: Boolean, listas: List<Lista>, mando: Mando, editar: Editar, corazon: () -> Unit, vetar: (Boolean) -> Unit, avisar: (String) -> Unit, corregir: (() -> Unit)?, verArtista: () -> Unit, cerrar: () -> Unit) {
    var elegir by remember { mutableStateOf(false) }
    var crear by remember { mutableStateOf(false) }
    if (crear) { PedirNombre("Nueva lista", "", cerrar) { n -> editar { agregar(crearLista(n), listOf(c.clave)) }; avisar("Agregada a «${n.trim()}»") }; return }
    Hoja(cerrar) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Portada(c, Modifier.size(60.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(c.titulo, color = Blanco, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text("${c.artista}  ·  ${c.album}", color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = Medida.borde, vertical = 8.dp), color = Raya)
            if (elegir) {
                Opcion(Dibujos.Agregar, "Nueva lista") { crear = true }
                listas.forEach { l ->
                    val ya = c.clave in l.claves
                    Opcion(if (ya) Dibujos.Listo else Dibujos.Lista, if (ya) "${l.nombre} (ya está)" else l.nombre) {
                        if (!ya) { editar { agregar(l.id, listOf(c.clave)) }; avisar("Agregada a «${l.nombre}»") }
                        cerrar()
                    }
                }
            } else {
                Opcion(Dibujos.Despues, "Que suene después de esta") { mando.ponerDeSiguiente(listOf(c)); avisar("Suena después de esta"); cerrar() }
                Opcion(Dibujos.Lista, "Poner al final de la cola") { mando.alFinal(listOf(c)); avisar("Agregada al final de la cola"); cerrar() }
                Opcion(if (favorita) Dibujos.CorazonLleno else Dibujos.Corazon, if (favorita) "Quitar de favoritas" else "Marcar favorita") { corazon(); cerrar() }
                Opcion(Dibujos.AgregarLista, "Agregar a una lista") { elegir = true }
                Opcion(if (vetada) Dibujos.SiSugerir else Dibujos.NoSugerir, if (vetada) "Volver a sugerírmela" else "No me la sugiera") {
                    vetar(!vetada); avisar(if (vetada) "Puede volver a salir en las sugerencias" else "No saldrá más en las sugerencias"); cerrar()
                }
                if (enLista != null) Opcion(Dibujos.Quitar, "Quitar de esta lista") { editar { quitar(enLista, listOf(c.clave)) }; cerrar() }
                if (corregir != null) Opcion(Dibujos.Editar, "Corregir nombre") { corregir(); cerrar() }
                val ctx = LocalContext.current
                Opcion(Dibujos.Compartir, "Compartir") { compartir(ctx, listOf(c)); cerrar() }
                Opcion(Dibujos.Artista, "Ver más de ${c.artista}") { verArtista(); cerrar() }
            }
        }
    }
}
