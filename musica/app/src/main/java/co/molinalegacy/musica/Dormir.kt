package co.molinalegacy.musica

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun HojaDormir(mando: Mando, avisar: (String) -> Unit, cerrar: () -> Unit) {
    var acabar by rememberSaveable { mutableStateOf(true) }
    var otro by rememberSaveable { mutableStateOf("") }
    val falta = faltaParaDormir(mando.sonando.dormir)
    fun poner(min: Int) { mando.dormir(min, acabar); avisar(if (min == 1) "La música se apaga en 1 minuto" else "La música se apaga en $min minutos"); cerrar() }
    Hoja(cerrar, "Apagar la música sola") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp).imePadding()) {
            Text(
                when { falta == null -> "Baja el volumen de a poco y pausa."; mando.sonando.dormir == AL_ACABAR -> "Se apaga al acabar esta canción."; else -> "Faltan $falta" },
                Modifier.padding(horizontal = Medida.borde).padding(bottom = 14.dp), if (falta == null) Gris else AcentoClaro, style = if (falta == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            )
            if (falta != null) BotonSuave("Quitar el temporizador", Modifier.fillMaxWidth().padding(horizontal = Medida.borde).padding(bottom = 14.dp)) { mando.dormir(0, false); avisar("Temporizador quitado"); cerrar() }
            listOf(10, 20, 30, 45, 60, 90).chunked(3).forEach { fila ->
                Row(Modifier.padding(horizontal = Medida.borde, vertical = 4.dp), Arrangement.spacedBy(8.dp)) { fila.forEach { m -> BotonSuave("$m min", Modifier.weight(1f)) { poner(m) } } }
            }
            BotonSuave("Al acabar esta", Modifier.fillMaxWidth().padding(horizontal = Medida.borde, vertical = 4.dp)) { mando.dormir(0, true); avisar("Se apaga al acabar esta canción"); cerrar() }
            Interruptor("Dejar terminar la canción", acabar) { acabar = it }
            Row(Modifier.padding(horizontal = Medida.borde), verticalAlignment = Alignment.CenterVertically) {
                val min = otro.toIntOrNull()?.takeIf { it in 1..999 }
                Campo("Otros minutos", otro, Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Number), { min?.let(::poner) }) { t -> otro = t.filter { it.isDigit() }.take(3) }
                BotonFuerte("Poner", Modifier.padding(start = 12.dp, top = 6.dp), si = min != null) { min?.let(::poner) }
            }
        }
    }
}
