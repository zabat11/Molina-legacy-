package co.molinalegacy.musica

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Lo que se puede hacer con los archivos del teléfono. Android siempre pregunta antes. */
class Taller(
    /** Cambiar archivos necesita Android 11 o más nuevo. */
    val puede: Boolean = true, val ocupado: Boolean = false, val pendientes: Int = 0,
    val corregir: (List<Pair<Cancion, Nombre>>) -> Unit = {}, val papelera: (List<Pair<Cancion, Cancion>>) -> Unit = {},
    val ocultar: (String, Boolean) -> Unit = { _, _ -> }, val rescatar: () -> Unit = {},
)

/** Lo que la app ya muestra, para dejarlo escrito dentro del archivo. */
fun Cancion.comoSeVe() = Nombre(titulo, artista.takeIf { it != ARTISTA_DESCONOCIDO }, null)

@Composable
fun PantallaOrdenar(col: Coleccion, t: Taller, volver: () -> Unit, nombres: () -> Unit, repetidas: () -> Unit, ocultar: () -> Unit) = Column {
    Barra("Ordenar mi música", volver)
    if (t.pendientes > 0) Renglon(Icons.Rounded.Healing, "Recuperar lo que quedó a medias", "El teléfono se apagó mientras se corregía: ${cuantas(t.pendientes)}", t.rescatar)
    if (t.puede) {
        Renglon(Icons.Rounded.DriveFileRenameOutline, "Nombres por corregir", if (col.porCorregir.isEmpty()) "Todos están bien" else cuantas(col.porCorregir.size), nombres)
        Renglon(Icons.Rounded.ContentCopy, "Canciones repetidas", col.repetidas.sumOf { it.size - 1 }.let { if (it == 0) "No hay" else if (it == 1) "Sobra 1" else "Sobran $it" }, repetidas)
    }
    Renglon(Icons.Rounded.FolderOff, "Carpetas ocultas", col.todasLasCarpetas.count { it.first in col.ocultas }.let { if (it == 0) "Ninguna" else if (it == 1) "1 carpeta" else "$it carpetas" }, ocultar)
    if (!t.puede) Text("Corregir nombres y quitar repetidas necesita Android 11 o más nuevo.", Modifier.padding(20.dp), Gris, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Hacer(texto: String, si: Boolean, ocupado: Boolean, accion: () -> Unit) = BotonFuerte(if (ocupado) "Trabajando…" else texto, Modifier.fillMaxWidth().padding(horizontal = Medida.borde, vertical = Medida.medio), si = si, ocupado = ocupado, alTocar = accion)

@Composable
private fun Marcable(si: Boolean, cambiar: (Boolean) -> Unit, contenido: @Composable ColumnScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(si, role = Role.Checkbox, onValueChange = cambiar).padding(start = Medida.borde, end = 8.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), content = contenido)
        Checkbox(si, null, Modifier.padding(12.dp), colors = CheckboxDefaults.colors(Acento, Gris, SobreAcento))
    }

private val guardaIds = androidx.compose.runtime.saveable.listSaver<Set<Long>, Long>({ it.toList() }, { it.toSet() })

@Composable
fun PantallaNombres(col: Coleccion, t: Taller, volver: () -> Unit) {
    var sin by rememberSaveable(stateSaver = guardaIds) { mutableStateOf(emptySet()) }
    val lista = col.porCorregir
    val marcadas = lista.filter { it.id !in sin }.take(300)
    Column(Modifier.fillMaxSize()) {
        Barra("Nombres por corregir", volver)
        if (lista.isEmpty()) { Vacio("Todos los MP3 tienen bien escrito su nombre.", Icons.Rounded.Check); return@Column }
        Nota("La app ya los muestra bien; aquí quedan escritos dentro del MP3, para verlos igual en el carro o en otra app. La música y la carátula no cambian, y usted no pierde lo que la app ha aprendido.")
        LazyColumn(Modifier.weight(1f)) {
            items(lista, { it.id }) { c ->
                Marcable(c.id !in sin, { sin = if (it) sin - c.id else sin + c.id }) {
                    Text(c.escrito.orEmpty(), color = Gris, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    Text(c.titulo, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(c.artista, color = AcentoClaro, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Hacer(if (marcadas.isEmpty()) "Marque alguna" else "Corregir ${cuantas(marcadas.size)}", marcadas.isNotEmpty(), t.ocupado) { t.corregir(marcadas.map { it to it.comoSeVe() }) }
    }
}

@Composable
fun PantallaRepetidas(col: Coleccion, t: Taller, volver: () -> Unit) {
    var quedan by rememberSaveable(stateSaver = guardaIds) { mutableStateOf(emptySet()) }
    var confirmar by remember { mutableStateOf(false) }
    // Por seguridad, de cada grupo siempre se conserva la primera.
    val sobran = col.repetidas.flatMap { g -> g.drop(1).filter { it.id !in quedan }.map { it to g[0] } }
    Column(Modifier.fillMaxSize()) {
        Barra("Canciones repetidas", volver)
        if (col.repetidas.isEmpty()) { Vacio("No encontré canciones repetidas.", Icons.Rounded.Check); return@Column }
        Nota("Arriba de cada grupo está la de mejor calidad, que se queda. Las marcadas van a la papelera del teléfono, donde duran 30 días por si se arrepiente.")
        LazyColumn(Modifier.weight(1f)) {
            col.repetidas.forEach { g ->
                item(g[0].id) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
                        Text("${g[0].titulo} · ${g[0].artista}", color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text("Se queda: ${g[0].detalle()}", color = AcentoClaro, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                items(g.drop(1), { it.id }) { c ->
                    Marcable(c.id !in quedan, { quedan = if (it) quedan - c.id else quedan + c.id }) {
                        Text(c.artista, color = Blanco, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(c.detalle(), color = Gris, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Hacer(if (sobran.isEmpty()) "Marque alguna" else "Mandar ${sobran.size} a la papelera", sobran.isNotEmpty(), t.ocupado) { confirmar = true }
    }
    if (confirmar) Dialogo("¿Mandar ${cuantas(sobran.size)} a la papelera?", "Sí, a la papelera", { confirmar = false; t.papelera(sobran) }, { confirmar = false }, "Óigalas antes si tiene dudas: a veces dos versiones se llaman igual.")
}

private fun Cancion.detalle() = "${tiempo(duracion)} · $calidad kbps · ${carpeta.ifEmpty { "Memoria del teléfono" }}"

@Composable
fun PantallaOcultar(col: Coleccion, t: Taller, volver: () -> Unit) = Column(Modifier.fillMaxSize()) {
    Barra("Carpetas ocultas", volver)
    Nota("Apague las que no son música, como los audios de WhatsApp. No se borra nada: solo dejan de salir aquí y en las sugerencias.")
    LazyColumn(Modifier.weight(1f)) {
        items(col.todasLasCarpetas, { it.first }) { (ruta, l) ->
            Interruptor(nombreCarpeta(ruta), ruta !in col.ocultas, "${cuantas(l.size)} · ${ruta.ifEmpty { "Carpeta principal" }}") { t.ocultar(ruta, !it) }
        }
    }
}

@Composable
fun CorregirNombre(c: Cancion, cerrar: () -> Unit, listo: (Nombre) -> Unit) {
    var titulo by rememberSaveable { mutableStateOf(c.titulo) }
    var artista by rememberSaveable { mutableStateOf(c.artista.takeIf { it != ARTISTA_DESCONOCIDO }.orEmpty()) }
    var album by rememberSaveable { mutableStateOf(c.album.takeIf { it != ALBUM_DESCONOCIDO }.orEmpty()) }
    Dialogo("Corregir nombre", "Guardar", { listo(Nombre(titulo.trim(), artista.trim().ifEmpty { null }, album.trim().ifEmpty { null })); cerrar() }, cerrar, puede = titulo.isNotBlank()) {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Campo("Canción", titulo, Modifier.fillMaxWidth()) { titulo = it.take(200) }
            Campo("Artista", artista, Modifier.fillMaxWidth()) { artista = it.take(200) }
            Campo("Álbum", album, Modifier.fillMaxWidth()) { album = it.take(200) }
        }
    }
}
