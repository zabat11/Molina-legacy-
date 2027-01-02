package co.molinalegacy.musica

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Las piezas con las que está hecha toda la app. Cada cosa tiene una sola versión:
 * si una pantalla necesita un botón, una fila o un diálogo, sale de aquí.
 */

// --- Barras y títulos ---

@Composable
fun Barra(titulo: String, volver: (() -> Unit)? = null, acciones: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (volver != null) Boton(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", volver) else Spacer(Modifier.width(14.dp))
        Text(titulo, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() }, Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        acciones()
    }

/** Título de una sección, con su explicación y una acción a la derecha si hacen falta. */
@Composable
fun Titulo(texto: String, detalle: String? = null, modifier: Modifier = Modifier, accion: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(start = Medida.borde, end = 6.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(texto, Modifier.semantics { heading() }, Blanco, style = MaterialTheme.typography.titleLarge)
            if (detalle != null) Text(detalle, color = Gris, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        accion()
    }

@Composable
fun Seccion(t: String) = Text(t, Modifier.padding(start = Medida.borde, top = 24.dp, bottom = 10.dp, end = Medida.borde).semantics { heading() }, Blanco, style = MaterialTheme.typography.titleMedium)

@Composable
fun Nota(t: String, modifier: Modifier = Modifier) = Text(t, modifier.padding(horizontal = Medida.borde, vertical = 6.dp), Gris, style = MaterialTheme.typography.bodyMedium)

// --- Botones ---

@Composable
fun Boton(icono: ImageVector, que: String, color: Color = Blanco, tam: Int = 24, alTocar: () -> Unit) =
    IconButton(alTocar, Modifier.size(maxOf(48, tam + 16).dp)) { Icon(icono, que, Modifier.size(tam.dp), color) }

@Composable
fun Boton(icono: ImageVector, que: String, alTocar: () -> Unit) = Boton(icono, que, Blanco, 24, alTocar)

/** Cede un poquito al tocarlo. */
@Composable
private fun Modifier.cede(i: MutableInteractionSource): Modifier {
    val tocado by i.collectIsPressedAsState()
    val s by animateFloatAsState(if (tocado) .94f else 1f, label = "cede")
    return graphicsLayer { scaleX = s; scaleY = s }
}

/** El botón redondo de reproducir, igual en toda la app. */
@Composable
fun BotonRedondo(icono: ImageVector, que: String, tam: Dp = 52.dp, alTocar: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    Box(Modifier.cede(i).size(tam).clip(CircleShape).background(Acento).clickable(i, LocalIndication.current, role = Role.Button, onClick = alTocar), Alignment.Center) { Icon(icono, que, Modifier.size(tam * .54f), SobreAcento) }
}

@Composable
fun BotonFuerte(texto: String, modifier: Modifier = Modifier, icono: ImageVector? = null, si: Boolean = true, ocupado: Boolean = false, alTocar: () -> Unit) = BotonLargo(texto, modifier, icono, si, ocupado, Acento, SobreAcento, alTocar)

@Composable
fun BotonSuave(texto: String, modifier: Modifier = Modifier, icono: ImageVector? = null, si: Boolean = true, alTocar: () -> Unit) = BotonLargo(texto, modifier, icono, si, false, SuperficieAlta, Blanco, alTocar)

@Composable
private fun BotonLargo(texto: String, modifier: Modifier, icono: ImageVector?, si: Boolean, ocupado: Boolean, fondo: Color, letra: Color, alTocar: () -> Unit) = Button(
    alTocar, modifier.heightIn(min = 48.dp), si && !ocupado, CircleShape, ButtonDefaults.buttonColors(fondo, letra, Superficie, Gris), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
) {
    if (ocupado) CircularProgressIndicator(Modifier.size(18.dp), AcentoClaro, 2.dp) else if (icono != null) Icon(icono, null, Modifier.size(20.dp))
    if (ocupado || icono != null) Spacer(Modifier.width(8.dp))
    Text(texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun BotonTexto(texto: String, si: Boolean = true, color: Color = AcentoClaro, alTocar: () -> Unit) = TextButton(alTocar, enabled = si) { Text(texto, color = if (si) color else Gris) }

// --- Superficies y filas ---

/** Un grupo de controles que van juntos. */
@Composable
fun Tarjeta(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().padding(horizontal = Medida.grande).clip(Forma.tarjeta).background(Superficie).padding(vertical = Medida.medio), content = contenido)

/** El cuadrito con icono que va al comienzo de una fila. */
@Composable
fun Sello(icono: ImageVector, tam: Dp = Medida.portada, color: Color = AcentoClaro) = Box(Modifier.size(tam).clip(Forma.portada).background(SuperficieAlta), Alignment.Center) { Icon(icono, null, Modifier.size(tam * .46f), color) }

/** Fila que lleva a otro lugar. */
@Composable
fun Renglon(icono: ImageVector, titulo: String, detalle: String, alTocar: () -> Unit) = Renglon(titulo, detalle, { Sello(icono) }, alTocar)

@Composable
fun Renglon(titulo: String, detalle: String, antes: @Composable () -> Unit, alTocar: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = alTocar).padding(start = Medida.borde, end = Medida.medio, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        antes()
        Column(Modifier.weight(1f).padding(horizontal = Medida.grande)) {
            Text(titulo, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, color = Gris, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Gris)
    }

/** Una acción dentro de una hoja. */
@Composable
fun Opcion(icono: ImageVector, texto: String, alTocar: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = alTocar).heightIn(min = 54.dp).padding(horizontal = Medida.borde, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, null, Modifier.size(Medida.icono), Gris)
        Text(texto, Modifier.padding(start = 20.dp), Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
    }

// --- Controles ---

@Composable
fun Palanca(si: Boolean) = Switch(
    si, null, colors = SwitchDefaults.colors(checkedThumbColor = SobreAcento, checkedTrackColor = Acento, uncheckedThumbColor = Gris, uncheckedTrackColor = SuperficieAlta, uncheckedBorderColor = Color(0xFF6B6B74)),
)

@Composable
fun Interruptor(que: String, si: Boolean, detalle: String? = null, cambiar: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(si, role = Role.Switch, onValueChange = cambiar).padding(horizontal = Medida.borde, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = Medida.grande)) {
        Text(que, color = Blanco, style = MaterialTheme.typography.bodyLarge)
        if (detalle != null) Text(detalle, Modifier.padding(top = 2.dp), Gris, style = MaterialTheme.typography.bodyMedium)
    }
    Palanca(si)
}

/** Opciones en fila, de las que se escoge una. */
@Composable
fun Opciones(nombres: List<String>, cual: Int, elegir: (Int) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Medida.borde), Arrangement.spacedBy(8.dp)) {
    nombres.forEachIndexed { i, n ->
        val si = i == cual
        val alaVista = remember { BringIntoViewRequester() }
        LaunchedEffect(si) { if (si) alaVista.bringIntoView() }
        Box(Modifier.heightIn(min = 48.dp).bringIntoViewRequester(alaVista).selectable(si, remember { MutableInteractionSource() }, null, role = Role.Tab) { elegir(i) }, Alignment.Center) {
            Text(n, Modifier.clip(CircleShape).background(if (si) Acento else SuperficieAlta).padding(horizontal = 16.dp, vertical = 9.dp), if (si) SobreAcento else Blanco, maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Opción con dibujo: se ve lo que se está escogiendo. */
@Composable
fun Cuadro(nombre: String, si: Boolean, elegir: () -> Unit, modifier: Modifier = Modifier, dibujo: @Composable BoxScope.() -> Unit) =
    Column(modifier.selectable(si, role = Role.RadioButton, onClick = elegir).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Forma.portadaGrande).background(Negro).border(if (si) 2.dp else 1.dp, if (si) AcentoClaro else Raya, Forma.portadaGrande), Alignment.Center, content = dibujo)
        Text(nombre, Modifier.padding(top = 6.dp), if (si) Blanco else Gris, textAlign = TextAlign.Center, maxLines = 2, style = MaterialTheme.typography.labelMedium)
    }

/** La barra que se arrastra: volumen de bajos, desenfoque o el avance de la canción. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Barrita(valor: Float, cambiar: (Float) -> Unit, modifier: Modifier = Modifier, rango: ClosedFloatingPointRange<Float> = 0f..1f, pasos: Int = 0, alSoltar: (() -> Unit)? = null, carril: (@Composable () -> Unit)? = null) = Slider(
    valor, cambiar, modifier, onValueChangeFinished = alSoltar, valueRange = rango, steps = pasos,
    thumb = { Box(Modifier.size(16.dp).background(Blanco, CircleShape)) },
    track = { e ->
        if (carril != null) carril() else Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x38FFFFFF))) {
            Box(Modifier.fillMaxWidth(((e.value - rango.start) / (rango.endInclusive - rango.start)).coerceIn(0f, 1f)).fillMaxHeight().background(Acento))
        }
    },
)

@Composable
fun Deslizador(que: String, valor: Float, lee: String = "${Math.round(valor * 100)} %", rango: ClosedFloatingPointRange<Float> = 0f..1f, pasos: Int = 0, cambiar: (Float) -> Unit) = Column(Modifier.padding(horizontal = Medida.borde)) {
    Row(Modifier.padding(top = 4.dp)) {
        Text(que, Modifier.weight(1f), Blanco, style = MaterialTheme.typography.bodyLarge)
        Text(lee, color = if (valor > rango.start) AcentoClaro else Gris, maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
    Barrita(valor, cambiar, Modifier.semantics { contentDescription = que }, rango, pasos)
}

@Composable
fun Campo(que: String, valor: String, modifier: Modifier = Modifier, teclado: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default, alAceptar: () -> Unit = {}, cambiar: (String) -> Unit) = OutlinedTextField(
    valor, cambiar, modifier, singleLine = true, label = { Text(que) }, shape = Forma.portadaGrande, keyboardOptions = teclado, keyboardActions = androidx.compose.foundation.text.KeyboardActions { alAceptar() },
    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AcentoClaro, focusedLabelColor = AcentoClaro, cursorColor = AcentoClaro, unfocusedBorderColor = Color(0xFF6B6B74), unfocusedLabelColor = Gris),
)

// --- Lo que se abre encima ---

@Composable
fun Menu(abierto: Boolean, cerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = DropdownMenu(abierto, cerrar, shape = Forma.tarjeta, containerColor = SuperficieAlta, content = contenido)

@Composable
fun EnMenu(texto: String, icono: ImageVector? = null, si: Boolean = false, alTocar: () -> Unit) = DropdownMenuItem(
    { Text(texto, color = if (si) AcentoClaro else Blanco, style = MaterialTheme.typography.bodyLarge) }, alTocar, leadingIcon = icono?.let { { Icon(it, null, tint = Gris) } }, contentPadding = PaddingValues(horizontal = Medida.grande),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Hoja(cerrar: () -> Unit, titulo: String? = null, contenido: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    cerrar, shape = Forma.hoja, containerColor = Negro2, contentColor = Blanco, dragHandle = { Box(Modifier.padding(vertical = 12.dp).size(36.dp, 4.dp).background(Color(0xFF4A4A52), CircleShape)) },
) {
    if (titulo != null) Text(titulo, Modifier.padding(horizontal = Medida.borde, vertical = 6.dp).semantics { heading() }, Blanco, style = MaterialTheme.typography.titleLarge)
    contenido()
}

@Composable
fun Dialogo(titulo: String, si: String, alSi: () -> Unit, cerrar: () -> Unit, texto: String? = null, puede: Boolean = true, no: String = "Cancelar", alNo: () -> Unit = cerrar, contenido: (@Composable () -> Unit)? = null) = AlertDialog(
    cerrar, title = { Text(titulo, style = MaterialTheme.typography.titleLarge) }, text = contenido ?: texto?.let { { Text(it, style = MaterialTheme.typography.bodyLarge) } },
    confirmButton = { BotonTexto(si, puede, alTocar = alSi) }, dismissButton = { BotonTexto(no, color = Gris, alTocar = alNo) }, containerColor = Superficie, titleContentColor = Blanco, textContentColor = Gris,
)

// --- Estados ---

/** Cuando no hay nada que mostrar se dice por qué y, si se puede, qué hacer. */
@Composable
fun Vacio(texto: String, icono: ImageVector = Icons.Rounded.MusicNote, accion: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), Arrangement.spacedBy(Medida.grande), Alignment.CenterHorizontally) {
    Box(Modifier.size(72.dp).background(Superficie, CircleShape), Alignment.Center) { Icon(icono, null, Modifier.size(32.dp), AcentoClaro) }
    Text(texto, color = Gris, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    accion?.invoke()
}

@Composable
fun Cargando(texto: String, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(Medida.grande), Alignment.CenterHorizontally) {
    CircularProgressIndicator(Modifier.size(36.dp), Acento, 3.dp, SuperficieAlta)
    Text(texto, color = Gris, style = MaterialTheme.typography.bodyLarge)
}

// --- Carátulas en grupo ---

/** Cuatro carátulas distintas del grupo, o una sola si no alcanzan. */
@Composable
fun Mosaico(canciones: List<Cancion>, icono: ImageVector, modifier: Modifier, forma: Shape = Forma.portada, lado: Int = 160) {
    val cuatro = remember(canciones) { canciones.asSequence().distinctBy { it.album + it.artista }.take(4).toList() }
    Box(modifier.clip(forma).background(SuperficieAlta), Alignment.Center) {
        when {
            cuatro.isEmpty() -> Icon(icono, null, Modifier.fillMaxSize(.4f), AcentoClaro)
            cuatro.size < 4 -> Portada(cuatro[0], Modifier.fillMaxSize(), lado = lado)
            else -> Column(verticalArrangement = Arrangement.spacedBy(1.dp)) { cuatro.chunked(2).forEach { par -> Row(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) { par.forEach { Portada(it, Modifier.weight(1f).fillMaxHeight(), forma = androidx.compose.ui.graphics.RectangleShape) } } } }
        }
    }
}
