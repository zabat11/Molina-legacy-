package co.molinalegacy.musica

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Recorre la app como lo haría una persona. Las imágenes quedan en app/build/pantallas. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w406dp-h904dp-xhdpi")
class PantallasTest {
    @get:Rule val regla = createComposeRule()
    private val foto = RoborazziOptions(taskType = RoborazziTaskType.Record)
    private fun foto(n: String) = captureScreenRoboImage("build/pantallas/$n.png", foto)

    private val musica = listOf(
        cancion(1, "Noche de río", "Los del Valle"), cancion(2, "Café amargo", "Sabana Norte"), cancion(3, "Camino a casa", "Sabana Norte"), cancion(4, "Ladera", "Marta Ruiz"),
        cancion(5, "Una canción con un nombre larguísimo que no cabe en el renglón", "Orquesta Filarmónica del Barrio San José"), cancion(6, "Luz de enero", ARTISTA_DESCONOCIDO), cancion(7, "Bogotá 3 a. m.", "Marta Ruiz"),
        cancion(8, "Viento", "Los del Valle"), cancion(9, "Vas d · 2026-12-31", "ElevenLabs", voz = true),
    )
    private val col = Coleccion(musica)
    private val hechos = mutableListOf<String>()
    private val mando = object : Mando {
        override var sonando by mutableStateOf(Sonando())
        override val posicion = 120_000L
        override fun miMezcla() { hechos += "mezcla" }
        override fun tocar(canciones: List<Cancion>, desde: Int, mezcla: Boolean) { hechos += "tocar ${canciones[desde].id}"; sonando = Sonando(canciones[desde], true) }
        override fun mezclar(canciones: List<Cancion>) { hechos += "mezclar ${canciones.size}" }
        override fun alternar() { sonando = sonando.copy(suena = !sonando.suena) }
        override fun siguiente() { hechos += "siguiente" }
        override fun anterior() { hechos += "anterior" }
        override fun ir(ms: Long) { hechos += "ir" }
        override fun aleatorio() { sonando = sonando.copy(aleatorio = !sonando.aleatorio) }
        override fun repetir() { sonando = sonando.copy(repetir = 2) }
        override fun ponerDeSiguiente(c: Cancion) { hechos += "despues ${c.id}" }
        override fun alFinal(c: Cancion) { hechos += "final ${c.id}" }
        override fun cola() = listOf(1 to "3", 2 to "4")
        override fun irACola(indice: Int) { hechos += "cola $indice" }
        override fun quitarDeCola(indice: Int) { hechos += "quitar $indice" }
    }
    private val memoria = Memoria(androidx.test.core.app.ApplicationProvider.getApplicationContext(), null)
    private var rec by mutableStateOf(Recuerdos())
    private val editar: Editar = { it(memoria); rec = Recuerdos(memoria.favoritas(), memoria.listas(), memoria.vetadas(), memoria.resumen()) }

    private val prop = Propuestas("Sábado en la noche", listOf(Sugerencia(musica[2], "La pone mucho en la noche"), Sugerencia(musica[7], "Suele ir después de «Camino a casa»"), Sugerencia(musica[3], "Hace 3 semanas no la oye"), Sugerencia(musica[5], "Casi no la ha oído")), listOf(Sugerencia(musica[3], "Hace 3 semanas no la oye")), 42)
    private fun abrir() = regla.setContent { Tema { Pantallas(col, rec, mando, editar, prop, { c, si -> editar { vetar(c.clave, si) } }, { hechos += "guardar" }) { hechos += "recuperar" } } }
    private fun tocar(t: String) { regla.onAllNodesWithText(t).onLast().performClick(); regla.waitForIdle() }
    private fun boton(t: String) { regla.onAllNodesWithContentDescription(t).onLast().performClick(); regla.waitForIdle() }

    @Test fun recorrido() {
        editar { marcarFavorita(musica[0].clave, true); crearLista("Para trabajar"); guardar(Escucha(1, musica[1].clave, 190_000, 200_000, Fin.COMPLETA, null)); guardar(Escucha(2, musica[1].clave, 190_000, 200_000, Fin.COMPLETA, null)); guardar(Escucha(3, musica[3].clave, 90_000, 200_000, Fin.SALTO, null)) }
        abrir(); foto("1-inicio")
        tocar("Mi mezcla"); assertEquals("mezcla", hechos.last())
        tocar("Canciones"); foto("2-canciones")
        regla.onNodeWithText("Vas d · 2026-12-31").assertDoesNotExist()
        tocar("Café amargo"); assertEquals("tocar 2", hechos.last())
        boton("Mezclar todo"); assertEquals("mezclar 8", hechos.last())
        regla.onAllNodesWithText("Sabana Norte").onLast().performClick(); regla.waitForIdle(); foto("3-grande")
        boton("Marcar favorita"); assertTrue(musica[1].clave in rec.favoritas)
        boton("Ver la cola"); foto("4-cola"); tocar("Camino a casa"); assertEquals("cola 1", hechos.last())
        boton("Opciones"); foto("5-opciones")
        tocar("No me la sugiera"); assertEquals(listOf(musica[1].clave), rec.vetadas); boton("Opciones")
        tocar("Agregar a una lista"); tocar("Para trabajar"); assertEquals(listOf(musica[1].clave), rec.listas.single().claves)
        boton("Cerrar"); boton("Volver")
        tocar("Mi memoria"); regla.onNodeWithText("2 veces  ·  Sabana Norte").assertExists(); foto("6-memoria"); tocar("Guardar una copia"); assertEquals("guardar", hechos.last()); tocar("Recuperar una copia"); tocar("Escoger archivo"); assertEquals("recuperar", hechos.last()); boton("Volver")
        tocar("Artistas"); foto("7-artistas"); tocar("Marta Ruiz"); regla.onNodeWithText("Ladera").assertExists(); boton("Volver"); boton("Volver")
        boton("Buscar"); regla.onNode(hasSetTextAction()).performTextInput("rio valle"); regla.waitForIdle(); regla.onNodeWithText("Noche de río").assertExists(); foto("8-buscar")
    }

    @Test fun permisoYVacio() {
        var con by mutableStateOf(false)
        regla.setContent { Tema { if (con) Pantallas(Coleccion(emptyList()), Recuerdos(), mando, editar) else PedirPermiso { con = true } } }
        foto("9-permiso"); tocar("Dar permiso"); tocar("Canciones"); foto("10-vacio")
    }
}
