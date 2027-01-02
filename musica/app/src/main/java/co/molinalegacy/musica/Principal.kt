package co.molinalegacy.musica

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

class Principal : ComponentActivity() {
    private val modelo: Modelo by viewModels()
    private val permiso = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private var concedido by mutableStateOf(false)
    private val pedir = registerForActivityResult(RequestPermission()) { si ->
        revisar()
        // Si Android ya no vuelve a preguntar, toca activarlo en los ajustes.
        if (!si && !shouldShowRequestPermissionRationale(permiso)) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private val avisar: (String) -> Unit = { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
    private val foto = registerForActivityResult(PickVisualMedia()) { it?.let { u -> modelo.escogerFoto(u, avisar) } }
    private val guardar = registerForActivityResult(CreateDocument("application/json")) { it?.let { u -> modelo.guardarCopia(u, avisar) } }
    private val recuperar = registerForActivityResult(OpenDocument()) { it?.let { u -> modelo.recuperarCopia(u, avisar) } }

    private var respuesta: ((Boolean) -> Unit)? = null
    private val cambio = registerForActivityResult(StartIntentSenderForResult()) { r -> respuesta?.invoke(r.resultCode == RESULT_OK); respuesta = null }

    /** Android muestra qué archivos son y usted decide. */
    private fun pedirCambio(p: PendingIntent, luego: (Boolean) -> Unit) { respuesta = luego; cambio.launch(IntentSenderRequest.Builder(p.intentSender).build()) }

    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            Tema(modelo.gusto) {
                if (!concedido) PedirPermiso { pedir.launch(permiso) }
                else Pantallas(modelo.coleccion, modelo.recuerdos, modelo, modelo::editar, modelo.propuestas, modelo::vetar, { guardar.launch("Molina Music ${LocalDate.now()}.json") }, { recuperar.launch(arrayOf("*/*")) },
                    Ajustes(modelo.gusto, modelo::aplicar, { foto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, modelo.fotoNueva, { modelo.fotoNueva = null }, modelo.sonido, modelo::ajustarSonido,
                        Taller(Build.VERSION.SDK_INT >= 30, modelo.ocupado, modelo.pendientes.size, { modelo.corregir(it, ::pedirCambio, avisar) }, { modelo.aLaPapelera(it, ::pedirCambio, avisar) }, modelo::ocultar) { modelo.rescatar(::pedirCambio, avisar) }))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        revisar() // al volver puede haber canciones nuevas
    }

    private fun revisar() {
        concedido = checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED
        if (concedido) modelo.leer()
    }
}
