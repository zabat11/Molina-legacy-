package co.molinalegacy.musica

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Lo que falta para que se apague la música, o null si no hay temporizador. */
@Composable
fun faltaParaDormir(hasta: Long): String? {
    var ahora by remember(hasta) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(hasta) { while (hasta > ahora) { delay(1000); ahora = SystemClock.elapsedRealtime() } }
    return when { hasta == AL_ACABAR -> "Al acabar"; hasta > ahora -> tiempo(hasta - ahora + 999); else -> null }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HojaDormir(mando: Mando, avisar: (String) -> Unit, cerrar: () -> Unit) {
    var acabar by rememberSaveable { mutableStateOf(true) }
    var otro by rememberSaveable { mutableStateOf("") }
    val falta = faltaParaDormir(mando.sonando.dormir)
    fun poner(min: Int) { mando.dormir(min, acabar); avisar(if (min == 1) "La música se apaga en 1 minuto" else "La música se apaga en $min minutos"); cerrar() }
    ModalBottomSheet(cerrar, containerColor = Panel) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding()) {
            Text("Apagar la música sola", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text(
                when { falta == null -> "Baja el volumen de a poco y pausa."; mando.sonando.dormir == AL_ACABAR -> "Se apaga al acabar esta canción."; else -> "Faltan $falta" },
                Modifier.padding(top = 4.dp, bottom = 12.dp), if (falta == null) Gris else AcentoClaro, style = MaterialTheme.typography.bodyMedium,
            )
            if (falta != null) OutlinedButton({ mando.dormir(0, false); avisar("Temporizador quitado"); cerrar() }, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Text("Quitar el temporizador", color = AcentoClaro) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 20, 30, 45, 60, 90).forEach { m -> SuggestionChip({ poner(m) }, { Text("$m min", color = Color.White) }) }
                SuggestionChip({ mando.dormir(0, true); avisar("Se apaga al acabar esta canción"); cerrar() }, { Text("Al acabar esta", color = Color.White) })
            }
            Row(Modifier.fillMaxWidth().toggleable(acabar, role = Role.Switch) { acabar = it }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Dejar terminar la canción", Modifier.weight(1f), Color.White, style = MaterialTheme.typography.bodyLarge)
                Switch(acabar, null)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val min = otro.toIntOrNull()?.takeIf { it in 1..999 }
                OutlinedTextField(otro, { t -> otro = t.filter { it.isDigit() }.take(3) }, Modifier.weight(1f), label = { Text("Otros minutos") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Button({ min?.let(::poner) }, Modifier.padding(start = 12.dp), enabled = min != null) { Text("Poner") }
            }
        }
    }
}
