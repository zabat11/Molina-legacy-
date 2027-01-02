package co.molinalegacy.musica

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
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
    private var col = Coleccion(musica)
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
        override fun ponerDeSiguiente(canciones: List<Cancion>) { hechos += "despues ${canciones.map { it.id }}" }
        override fun alFinal(canciones: List<Cancion>) { hechos += "final ${canciones.map { it.id }}" }
        override fun dormir(minutos: Int, acabar: Boolean) { hechos += "dormir $minutos $acabar"; sonando = sonando.copy(dormir = if (minutos > 0) android.os.SystemClock.elapsedRealtime() + minutos * 60_000L else if (acabar) AL_ACABAR else 0) }
        override fun cola() = listOf(1 to "3", 2 to "4")
        override fun irACola(indice: Int) { hechos += "cola $indice" }
        override fun quitarDeCola(indice: Int) { hechos += "quitar $indice" }
    }
    private val memoria = Memoria(androidx.test.core.app.ApplicationProvider.getApplicationContext(), null)
    private var rec by mutableStateOf(Recuerdos())
    private val editar: Editar = { it(memoria); rec = Recuerdos(memoria.favoritas(), memoria.listas(), memoria.vetadas(), memoria.resumen()) }

    private val prop = Propuestas("Sábado en la noche", listOf(Sugerencia(musica[2], "La pone mucho en la noche"), Sugerencia(musica[7], "Suele ir después de «Camino a casa»"), Sugerencia(musica[3], "Hace 3 semanas no la oye"), Sugerencia(musica[5], "Casi no la ha oído")), listOf(Sugerencia(musica[3], "Hace 3 semanas no la oye")), 42)
    private var gusto by mutableStateOf(Gusto())
    private var fotoNueva by mutableStateOf<String?>(null)
    private var sonido by mutableStateOf(Sonido())
    private val taller = Taller(corregir = { l -> hechos += "corregir ${l.map { it.first.id to it.second }}" }, papelera = { l -> hechos += "papelera ${l.map { it.first.id to it.second.id }}" }, ocultar = { c, si -> hechos += "ocultar $c $si" })
    private fun abrir() = regla.setContent {
        Tema(gusto) { Pantallas(col, rec, mando, editar, prop, { c, si -> editar { vetar(c.clave, si) } }, { hechos += "guardar" }, { hechos += "recuperar" }, Ajustes(gusto, { gusto = it }, { hechos += "foto" }, fotoNueva, { fotoNueva = null }, sonido, { sonido = it }, taller)) }
    }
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
        alInicio("Mi memoria"); tocar("Mi memoria"); regla.onNodeWithText("2 veces  ·  Sabana Norte").assertExists(); foto("6-memoria"); tocar("Guardar una copia"); assertEquals("guardar", hechos.last()); tocar("Recuperar una copia"); tocar("Escoger archivo"); assertEquals("recuperar", hechos.last()); boton("Volver")
        alInicio("Artistas"); tocar("Artistas"); foto("7-artistas"); tocar("Marta Ruiz"); regla.onNodeWithText("Ladera").assertExists(); boton("Volver"); boton("Volver")
        boton("Buscar"); regla.onNode(hasSetTextAction()).performTextInput("rio valle"); regla.waitForIdle(); regla.onNodeWithText("Noche de río").assertExists(); foto("8-buscar")
    }

    /** Hay varias listas a la vez en el inicio; esta es la que baja. */
    private fun alInicio(t: String) { regla.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasAnyDescendant(hasText(t)) or hasText(t)); regla.waitForIdle() }

    /** Carátulas de mentira, todas distintas, para ver el diseño como quedaría con música de verdad. */
    private fun conCaratulas(ver: () -> Unit) {
        val tintas = listOf(0xFF1E6FA8, 0xFFFF8A3D, 0xFF0F3D3E, 0xFFE2DCC8, 0xFF7B2D43, 0xFFF2C14E, 0xFF2E4057, 0xFFD1495B, 0xFF66A182, 0xFFEDAE49)
        musica.forEachIndexed { n, c -> for (lado in listOf(160, 320, 720)) portadas.put("${c.id}/$lado", android.graphics.Bitmap.createBitmap(lado, lado, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            val p = android.graphics.Paint(1); val l = lado.toFloat()
            android.graphics.Canvas(b).apply {
                drawColor(tintas[n % 10].toInt()); p.color = tintas[(n * 3 + 1) % 10].toInt()
                when (n % 3) { 0 -> drawCircle(l * .62f, l * .45f, l * .3f, p); 1 -> drawRect(l * .15f, l * .5f, l * .85f, l, p); else -> repeat(5) { drawRect(0f, l * (.1f + it * .18f), l, l * (.17f + it * .18f), p) } }
            }
        }) }
        try { ver() } finally { portadas.evictAll() }
    }

    /** Las pantallas principales en este tamaño; lo importante tiene que poderse tocar. */
    private fun enTamano(n: String) = conCaratulas {
        editar { crearLista("Para trabajar"); agregar(listas().first().id, musica.take(5).map { it.clave }); marcarFavoritas(musica.take(4).map { it.clave }); guardar(Escucha(1, musica[1].clave, 190_000, 200_000, Fin.COMPLETA, null)) }
        mando.sonando = Sonando(musica[1], true)
        abrir(); foto("$n-1-inicio")
        alInicio("Listas automáticas"); foto("$n-2-listas")
        alInicio("Para trabajar"); tocar("Para trabajar"); foto("$n-3-lista"); boton("Reproducir desde la primera"); assertEquals("tocar 1", hechos.last()); boton("Volver")
        boton("Buscar"); foto("$n-4-buscar"); boton("Volver")
        alInicio("Álbumes"); tocar("Álbumes"); foto("$n-5-albumes"); boton("Volver")
        regla.onAllNodes(hasClickLabel("Abrir el reproductor")).onFirst().performClick(); regla.waitForIdle(); Thread.sleep(200); regla.waitForIdle(); foto("$n-6-grande")
        listOf("Cerrar", "Opciones", "Anterior", "Siguiente", "Aleatorio", "Repetir", "Ver la cola", "Sonido", "Temporizador", "Avance de la canción").forEach { b -> regla.onAllNodesWithContentDescription(b).onLast().performScrollToSiSePuede().assertIsDisplayed() }
        boton("Sonido"); foto("$n-7-sonido"); boton("Volver"); boton("A mi manera"); foto("$n-8-manera")
    }
    private fun hasClickLabel(t: String) = SemanticsMatcher("toque: $t") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == t }
    private fun SemanticsNodeInteraction.performScrollToSiSePuede() = apply { runCatching { performScrollTo() } }

    @Test fun tamanoNormal() = enTamano("n")
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun telefonoPequeno() = enTamano("p")
    @Test @Config(qualifiers = "w904dp-h406dp-land-xhdpi") fun telefonoAcostado() = enTamano("a")
    @Test @Config(qualifiers = "w800dp-h1180dp-hdpi") fun tableta() = enTamano("t")
    @Test fun letraMuyGrande() { gusto = Gusto(tamano = 1.3f, ocultas = emptySet()); enTamano("g") }

    /** Todos los dibujos propios, en grande, en chiquito y de un solo color. Ninguno puede quedar vacío ni salirse de su cuadro. */
    @Test fun dibujos() {
        val todos = Dibujos::class.java.declaredFields.filter { it.type == Dibujo::class.java }.map { it.isAccessible = true; it.name to it.get(Dibujos) as Dibujo }
        assertTrue(todos.size > 50)
        todos.forEach { (n, d) ->
            val r = android.graphics.RectF(); d.figura.computeBounds(r, true); val t = android.graphics.RectF(); d.toque.computeBounds(t, true); if (!t.isEmpty) r.union(t)
            assertTrue("$n $r", r.width() > 60 && r.left >= 0 && r.top >= 0 && r.right <= 480 && r.bottom <= 480)
        }
        regla.setContent { Tema(Gusto()) { androidx.compose.foundation.layout.Column(Modifier.background(Negro)) { todos.chunked(6).forEach { f -> androidx.compose.foundation.layout.Row { f.forEach { (n, d) ->
            androidx.compose.foundation.layout.Column(Modifier.size(66.dp, 74.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                IconoMarca(d, Modifier.size(38.dp))
                androidx.compose.foundation.layout.Row { IconoMarca(d, Modifier.size(18.dp)); Icono(d, null, Modifier.size(18.dp), Gris) }
                androidx.compose.material3.Text(n, color = Gris, maxLines = 1, style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
            }
        } } } } } }
        foto("dibujos")
    }

    /** El ícono en las formas que usan los teléfonos, el de un solo color y el de las notificaciones. */
    @Test fun iconos() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val icono = app.getDrawable(R.mipmap.icono) as android.graphics.drawable.AdaptiveIconDrawable
        val b = android.graphics.Bitmap.createBitmap(1500, 400, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply {
            drawColor(0xFF4A6A7A.toInt())
            val capas = listOf(icono.background, icono.foreground)
            fun poner(x: Float, radio: Float, dibujos: List<android.graphics.drawable.Drawable>) {
                save(); clipPath(android.graphics.Path().apply { addRoundRect(x, 40f, x + 320, 360f, radio, radio, android.graphics.Path.Direction.CW) }); translate(x - 80, -40f)
                dibujos.forEach { it.setBounds(0, 0, 480, 480); it.draw(this) }; restore()
            }
            poner(20f, 160f, capas); poner(380f, 90f, capas)
            poner(740f, 160f, listOf(android.graphics.drawable.ColorDrawable(0xFF2A2440.toInt()), icono.monochrome!!.mutate().apply { setTint(0xFFD9C8FF.toInt()) }))
            val mini = app.getDrawable(R.drawable.logo_mini)!!
            listOf(Triple(1100, 40, 240), Triple(1380, 40, 72), Triple(1380, 200, 36)).forEach { (x, y, l) -> mini.setBounds(x, y, x + l, y + l); mini.draw(this) }
            // Que no salga vacío: la M y el triángulo pintan, el hueco entre los dos no.
        }
        assertEquals(0xFFFFFFFF.toInt(), b.getPixel(1100 + 30, 40 + 120)); assertNotEquals(0xFFFFFFFF.toInt(), b.getPixel(1100 + 110, 40 + 190)); assertEquals(0xFFFFFFFF.toInt(), b.getPixel(1100 + 185, 40 + 170))
        java.io.File("build/pantallas/iconos.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Una foto muy clara: lo más difícil para leer encima. */
    private fun fotoClara() = "fondo-1.jpg".also { n ->
        val b = android.graphics.Bitmap.createBitmap(300, 600, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply {
            drawColor(0xFFF7F3E6.toInt())
            listOf(0xFF7EC8E3, 0xFFF4A259, 0xFF8CB369).forEachIndexed { i, c -> drawCircle(70f + i * 80, 120f + i * 180, 90f, android.graphics.Paint().apply { color = c.toInt() }) }
        }
        java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, n).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun bajarA(t: String) { regla.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(t) or hasContentDescription(t)); regla.waitForIdle() }

    @Test fun aMiManera() {
        mando.sonando = Sonando(musica[1], true)
        abrir(); boton("A mi manera"); foto("11-manera")
        tocar("Una foto mía"); assertEquals("foto", hechos.last())
        fotoNueva = fotoClara(); regla.waitForIdle(); assertNull(fotoNueva)
        tocar("Color"); boton("Dorado")
        regla.waitUntil(5000) { Thread.sleep(50); true }; foto("12-foto"); Thread.sleep(300); regla.waitForIdle(); foto("12b-foto")
        tocar("Muy grande"); foto("13a-color"); tocar("Reproductor"); foto("13b-reproductor"); tocar("Cuadrada")
        bajarA("Atrás y adelante 10 segundos"); tocar("Atrás y adelante 10 segundos")
        tocar("Inicio"); boton("Subir Los cuadros"); bajarA("Álbumes"); tocar("Álbumes"); foto("13-piezas")
        assertEquals(Gusto(), gusto)
        boton("Volver"); regla.onNodeWithText("Todavía no los ha guardado.").assertExists(); tocar("Guardarlos")
        assertEquals(Fondo.FOTO, gusto.fondo); assertFalse(gusto.redonda); assertEquals(1.3f, gusto.tamano); assertEquals(0xFFD4AF37.toInt(), gusto.color)
        assertEquals(listOf(Pieza.CUADRICULA, Pieza.PARA_USTED, Pieza.LISTAS), gusto.visibles(Grupo.INICIO)); assertFalse(Pieza.ALBUMES in gusto)
        Thread.sleep(300); regla.waitForIdle(); foto("14-inicio-suyo"); regla.onNodeWithText("Álbumes").assertDoesNotExist()
        regla.onAllNodesWithText("Café amargo").onLast().performClick(); regla.waitForIdle(); foto("15-grande-suyo")
        boton("Adelante 10 segundos"); assertEquals("ir", hechos.last())
        boton("Cerrar"); boton("A mi manera"); bajarA("Volver al diseño original"); tocar("Volver al diseño original"); tocar("Aplicar"); assertEquals(Gusto(), gusto)
    }

    @Test fun temporizador() {
        mando.sonando = Sonando(musica[1], true)
        abrir(); boton("Más opciones"); tocar("Temporizador"); foto("16-dormir"); tocar("30 min"); assertEquals("dormir 30 true", hechos.last())
        boton("Temporizador"); regla.onNodeWithText("Faltan", substring = true).assertExists(); tocar("Quitar el temporizador"); assertEquals("dormir 0 false", hechos.last())
        boton("Más opciones"); tocar("Temporizador"); regla.onNode(hasSetTextAction()).performTextInput("25"); tocar("Poner"); assertEquals("dormir 25 true", hechos.last())
    }

    @Test fun pantallaDeSonido() {
        mando.sonando = Sonando(musica[1], true)
        abrir(); regla.onAllNodesWithText("Café amargo").onLast().performClick(); regla.waitForIdle(); boton("Sonido"); foto("21-sonido")
        tocar("Más bajos"); assertTrue(sonido.activo); assertEquals(preajustes[1].second, sonido.bandas); foto("22-sonido-bajos")
        regla.onNodeWithContentDescription("1000 hercios", substring = true).performTouchInput { down(center); moveTo(topCenter); up() }; regla.waitForIdle()
        assertEquals(12f, sonido.bandas[5]); assertEquals(6f, sonido.bandas[0])
        regla.onNodeWithText("Volumen parejo").performScrollTo().performClick(); assertTrue(sonido.parejo)
        regla.onNodeWithContentDescription("Paso suave").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(5f) }; assertEquals(5, sonido.cruce); regla.onNodeWithText("Adelanto de la siguiente").performScrollTo().performClick(); assertEquals(12, sonido.adelanto)
        regla.onNodeWithContentDescription("Cuánto dura").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(15f) }; assertEquals(15, sonido.adelanto); regla.onNodeWithText("Volumen parejo").performScrollTo(); regla.waitForIdle(); foto("23-sonido-abajo")
        regla.onNodeWithText("Voz de Molina Legacy").performScrollTo().performClick(); assertEquals(2, sonido.locucion); tocar("Seguido"); assertEquals(3, sonido.locucion); foto("24-sonido-voz"); tocar("Voz de Molina Legacy"); assertEquals(0, sonido.locucion)
    }

    @Test fun ordenarLaMusica() {
        val a = musica[1].copy(mp3 = true, escrito = "Sabana Norte - Café amargo (Video Oficial) [320kbps]", bytes = 4_800_000); val b = a.copy(id = 99, bytes = 3_200_000, carpeta = "Download", escrito = null)
        col = Coleccion(musica - musica[1] + a + b + cancion(50, "Nota de voz").copy(carpeta = "WhatsApp Audio"), setOf("WhatsApp Audio"))
        abrir(); regla.onNodeWithText("Nota de voz").assertDoesNotExist()
        boton("Más opciones"); foto("24-menu"); tocar("Ordenar mi música"); foto("25-ordenar")
        tocar("Nombres por corregir"); foto("26-nombres"); tocar("Corregir 1 canción"); assertEquals("corregir [(2, Nombre(titulo=Café amargo, artista=Sabana Norte, album=null))]", hechos.last()); boton("Volver")
        tocar("Canciones repetidas"); foto("27-repetidas"); tocar("Mandar 1 a la papelera"); tocar("Sí, a la papelera"); assertEquals("papelera [(99, 2)]", hechos.last()); boton("Volver")
        tocar("Carpetas ocultas"); foto("28-ocultas"); tocar("WhatsApp Audio"); assertEquals("ocultar WhatsApp Audio false", hechos.last())
    }

    @Test fun variasCanciones() {
        editar { crearLista("Para trabajar") }
        abrir(); tocar("Canciones")
        regla.onNodeWithText("Café amargo").performTouchInput { longClick() }; regla.waitForIdle(); tocar("Camino a casa"); foto("17-varias")
        assertTrue(hechos.isEmpty())
        boton("Agregar a una lista"); tocar("Para trabajar"); assertEquals(setOf(musica[1].clave, musica[2].clave), rec.listas.single().claves.toSet())
        regla.onNodeWithText("Ladera").performTouchInput { longClick() }; regla.waitForIdle(); boton("Seleccionar todas"); boton("Más acciones"); tocar("Marcar favoritas"); assertEquals(8, rec.favoritas.size)
        regla.onNodeWithText("Ladera").performTouchInput { longClick() }; regla.waitForIdle(); boton("Más acciones"); tocar("Poner al final de la cola"); assertEquals("final [4]", hechos.last())
        tocar("Ladera"); assertTrue(hechos.last().startsWith("tocar"))
    }

    /** Si Android solo da la carátula chica, la rueda la muestra en vez de la nota. */
    @Test fun caratulaEnLaRueda() {
        val b = android.graphics.Bitmap.createBitmap(160, 160, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply { drawColor(0xFF1E6FA8.toInt()); drawCircle(80f, 80f, 45f, android.graphics.Paint().apply { color = 0xFFFF8A3D.toInt() }) }
        portadas.put("${musica[1].id}/160", b)
        try {
            mando.sonando = Sonando(musica[1], true)
            abrir(); regla.onAllNodesWithText("Café amargo").onLast().performClick(); regla.waitForIdle(); Thread.sleep(300); regla.waitForIdle(); foto("18-caratula")
            val p = android.graphics.BitmapFactory.decodeFile("build/pantallas/18-caratula.png")
            val centro = p.getPixel(p.width / 2, (p.height * .415f).toInt())
            assertTrue(Integer.toHexString(centro), android.graphics.Color.red(centro) > 230 && android.graphics.Color.blue(centro) < 90)
        } finally { portadas.evictAll() }
    }

    @Test fun efectosDeLaRueda() {
        mando.sonando = Sonando(musica[1], true)
        abrir(); regla.onAllNodesWithText("Café amargo").onLast().performClick(); regla.waitForIdle()
        boton("Efectos de la rueda"); tocar("Puntos"); assertEquals(Efecto.PUNTOS, gusto.efecto); foto("19-escoger")
        tocar("Sin efecto"); assertEquals(Efecto.NINGUNO, gusto.efecto)
        boton("Efectos de la rueda"); regla.onNodeWithText("Puntos").assertDoesNotExist()
    }

    @Test fun todosLosEfectos() {
        val o = Onda.deMuestra(); val quieta = Onda()
        regla.setContent { Tema { androidx.compose.foundation.layout.Column(Modifier.background(Color.Black)) {
            (Efecto.entries.drop(1).chunked(2)).forEach { par -> androidx.compose.foundation.layout.Row { par.forEach { e ->
                androidx.compose.foundation.Canvas(Modifier.size(200.dp)) { dibujar(e, quieta, Color.Red); drawRect(Color.Black); dibujar(e, o, Color(0xFFB58CFF)); drawCircle(Color(0xFF1B3A5C), size.minDimension / 2 * PARTE_CARATULA) }
            } } }
        } } }
        foto("20-efectos")
    }

    @Test fun buscaLaCaratulaDondeEste() {
        fun b(n: Int) = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        assertEquals(700, buscarPortada(720, { b(700) }, { b(it) })!!.width)
        assertEquals(160, buscarPortada(720, { null }, { if (it <= 160) b(it) else null })!!.width)
        assertEquals(90, buscarPortada(160, { b(90) }, { null })!!.width); assertNull(buscarPortada(720, { null }, { null }))
        val jpg = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(1500, 1000, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        achicar(jpg, 500)!!.let { assertEquals(750 to 500, it.width to it.height) }
        assertEquals(1000, achicar(jpg, 2000)!!.height); assertNull(achicar(byteArrayOf(1, 2, 3), 720))
    }

    @Test fun permisoYVacio() {
        var con by mutableStateOf(false)
        regla.setContent { Tema { if (con) Pantallas(Coleccion(emptyList()), Recuerdos(), mando, editar) else PedirPermiso { con = true } } }
        foto("9-permiso"); tocar("Dar permiso"); tocar("Canciones"); foto("10-vacio")
    }

    /** Escoge "Agregadas hace poco", cierra la app, la vuelve a abrir, y sigue igual. */
    @Test fun elOrdenSeQueda() {
        var vez by mutableStateOf(0)
        val raras = musica.mapIndexed { i, c -> c.copy(agregada = (i * 7 % musica.size).toLong()) }
        regla.setContent { Tema(gusto) { androidx.compose.runtime.key(vez) { ListaCanciones("Biblioteca", raras, mando, {}, { _, _ -> }, ordenable = true) } } }
        fun de(c: Cancion) = regla.onAllNodesWithText(c.titulo).onFirst().fetchSemanticsNode().positionInRoot.y
        val nuevas = raras.sortedByDescending { it.agregada }.take(3)
        boton("Ordenar"); tocar("Agregadas hace poco")
        assertTrue(de(nuevas[0]) < de(nuevas[1]) && de(nuevas[1]) < de(nuevas[2]))
        vez++; regla.waitForIdle()
        assertTrue(de(nuevas[0]) < de(nuevas[1]) && de(nuevas[1]) < de(nuevas[2])); foto("26-orden-guardado")
        boton("Ordenar"); tocar("Por título"); vez++; regla.waitForIdle()
        assertEquals(Orden.TITULO, ordenGuardado(androidx.test.core.app.ApplicationProvider.getApplicationContext())); assertTrue(de(raras[0]) < de(raras[1]))
    }

    /** El fondo cambia de colores con la música, se mueve, no deja nada claro detrás de las letras, y la carátula queda igual. */
    @Test fun pinturaLiquida() = conCaratulas {
        fun leer(n: String) = android.graphics.BitmapFactory.decodeFile("build/pantallas/$n.png")
        val colores = (1L..8L).map { portadas.get("$it/160") }
        var t by mutableStateOf(0f); var ver by mutableStateOf(true)
        mando.sonando = Sonando(musica[1], true)
        regla.setContent { Tema(gusto) { if (ver) Pintura(paleta(colores, 1), paleta(colores, 2), { 1f }, { t }) else androidx.compose.runtime.CompositionLocalProvider(LocalMusica provides musica) { ReproductorGrande(musica[1], false, mando, {}, {}, {}, {}, { gusto = it }, {}, {}) } } }
        foto("29-pintura"); val a = leer("29-pintura"); t = 6f; regla.waitForIdle(); foto("29-pintura"); val b = leer("29-pintura")
        var mueve = 0; var total = 0
        for (x in 0 until a.width step 9) for (y in 0 until a.height step 9) {
            total++; if (a.getPixel(x, y) != b.getPixel(x, y)) mueve++
            val libre = contraste(0xFFFFFFFF.toInt(), b.getPixel(x, y)); assertTrue("$x,$y $libre", libre >= if (y > a.height * .68f) 4.5 else 3.0)
        }
        assertTrue("$mueve de $total", mueve > total / 3)
        t = VUELTA; regla.waitForIdle(); foto("29-pintura"); val c = leer("29-pintura")
        for (x in 0 until a.width step 40) for (y in 0 until a.height step 40) assertEquals(android.graphics.Color.red(a.getPixel(x, y)).toFloat(), android.graphics.Color.red(c.getPixel(x, y)).toFloat(), 12f)
        ver = false; regla.waitForIdle(); Thread.sleep(400); regla.waitForIdle(); foto("29-pintura"); val con = leer("29-pintura")
        gusto = gusto.copy(pintura = false); regla.waitForIdle(); foto("30-sin-pintura"); val sin = leer("30-sin-pintura")
        for (d in -100..100 step 20) assertEquals("la carátula no se toca", sin.getPixel(sin.width / 2 + d, (sin.height * .38f).toInt()), con.getPixel(con.width / 2 + d, (con.height * .38f).toInt()))
        assertNotEquals(sin.getPixel(30, sin.height / 2), con.getPixel(30, con.height / 2))
    }

    @Test fun porElFondoPasanTodas() {
        val muchas = (1L..100L).map { cancion(it, "C$it", "A").copy(album = "Disco ${it % 90}") } + cancion(200, "Voz", "E", voz = true)
        val b = android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888); val salieron = HashSet<Long>()
        val t = Tandas(muchas, 5); repeat(5) { assertEquals(FOTOS, t.siguiente { c -> salieron += c.id; b }.size) }
        assertFalse(200L in salieron); assertTrue("${salieron.size}", salieron.size >= 95)
        assertTrue(Tandas(muchas).siguiente { null }.isEmpty()); assertTrue(Tandas(emptyList()).siguiente { b }.isEmpty())
    }
}
