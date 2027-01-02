package co.molinalegacy.musica

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Toda la música, para pintar el fondo con sus carátulas. */
val LocalMusica = staticCompositionLocalOf<List<Cancion>> { emptyList() }

private const val COLUMNAS = 4
private const val FILAS = 7
internal const val FOTOS = COLUMNAS * FILAS

/** La paleta: las carátulas regadas y con los bordes fundidos, para que al moverse no se vean cuadritos. */
internal fun paleta(fotos: List<Bitmap>, semilla: Int): Bitmap {
    val celda = 96
    val b = Bitmap.createBitmap(COLUMNAS * celda, FILAS * celda, Bitmap.Config.ARGB_8888)
    val lienzo = Canvas(b); lienzo.drawColor(0xFF101014.toInt())
    val azar = Random(semilla)
    val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val borde = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    for ((n, puesto) in (0 until FOTOS).shuffled(azar).withIndex()) {
        // La foto puede venir en memoria de la tarjeta gráfica, y ahí este lienzo no la puede leer.
        val foto = fotos[n % fotos.size].let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it } ?: continue
        val x = (puesto % COLUMNAS + .5f + azar.nextFloat() * .3f - .15f) * celda; val y = (puesto / COLUMNAS + .5f + azar.nextFloat() * .3f - .15f) * celda
        val r = celda * .98f
        val donde = RectF(x - r, y - r, x + r, y + r)
        lienzo.saveLayer(donde, null)
        lienzo.drawBitmap(foto, null, donde, p)
        borde.shader = RadialGradient(x, y, r, intArrayOf(-1, -1, 0), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        lienzo.drawPaint(borde)
        lienzo.restore()
    }
    return b
}

/** Reparte las canciones por tandas: con cada canción entran otras carátulas, hasta pasar por todas. */
internal class Tandas(musica: List<Cancion>, semilla: Int = Random.nextInt()) {
    private val orden = musica.filter { !it.voz }.shuffled(Random(semilla))
    private var va = 0
    fun hay() = orden.isNotEmpty()
    /** Hasta [cuantas] fotos distintas; mira a lo sumo [tope] canciones, porque muchas pueden no traer carátula. */
    fun siguiente(cuantas: Int = FOTOS, tope: Int = 90, foto: (Cancion) -> Bitmap?): List<Bitmap> {
        val salen = ArrayList<Bitmap>(); val vistos = HashSet<String>()
        repeat(minOf(tope, orden.size)) {
            if (salen.size == cuantas) return salen
            val c = orden[va]; va = (va + 1) % orden.size
            // De un mismo álbum basta una.
            if (c.album == ALBUM_DESCONOCIDO || vistos.add("${c.carpeta}/${c.album}")) foto(c)?.let { salen += it }
        }
        return salen
    }
}

/** Lo último que se pintó: al volver a abrir el reproductor sigue ahí, sin parpadeo. */
private object Pintado { var musica: List<Cancion>? = null; var tandas: Tandas? = null; var cancion = 0L; var antes: Bitmap? = null; var ahora: Bitmap? = null; var reloj = 0f }

/**
 * Pintura líquida hecha con las carátulas de toda la música. Se mueve despacio mientras suena y se queda quieta en pausa.
 * Mientras no haya ninguna carátula se ve [sinFotos].
 */
@Composable
fun PinturaLiquida(c: Cancion?, suena: Boolean, sinFotos: @Composable () -> Unit) {
    val musica = LocalMusica.current
    val ctx = LocalContext.current
    val vida = LocalLifecycleOwner.current
    var fotos by remember { mutableStateOf(if (Pintado.musica === musica) Pintado.antes to Pintado.ahora else null to null) }
    val mezcla = remember { mutableFloatStateOf(1f) }
    val reloj = remember { mutableFloatStateOf(Pintado.reloj) }
    LaunchedEffect(musica, c?.id) {
        if (Pintado.musica === musica && Pintado.cancion == c?.id && Pintado.ahora != null) return@LaunchedEffect
        val nueva = withContext(Dispatchers.IO) {
            val t = Pintado.tandas.takeIf { Pintado.musica === musica } ?: Tandas(musica)
            Pintado.tandas = t; Pintado.musica = musica
            runCatching { t.siguiente { portadaChica(ctx, it) }.takeIf { it.isNotEmpty() }?.let { paleta(it, (c?.id ?: 0).toInt()) } }.getOrNull()
        } ?: return@LaunchedEffect
        val vieja = fotos.second
        Pintado.cancion = c?.id ?: 0; Pintado.antes = vieja; Pintado.ahora = nueva
        mezcla.floatValue = if (vieja == null) 1f else 0f
        fotos = vieja to nueva
        // Los colores nuevos entran despacio, como si se revolvieran con los de antes.
        var desde = -1L
        while (mezcla.floatValue < 1f) withInfiniteAnimationFrameMillis { t -> if (desde < 0) desde = t; mezcla.floatValue = ((t - desde) / 2500f).coerceAtMost(1f) }
    }
    LaunchedEffect(suena, vida) {
        if (suena) vida.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var antes = -1L
            // Va tan despacio que con 30 cuadros por segundo basta, y así gasta menos batería.
            while (true) withInfiniteAnimationFrameMillis { t ->
                if (antes < 0) antes = t
                if (t - antes >= 30) { reloj.floatValue = (reloj.floatValue + (t - antes).coerceAtMost(100) / 1000f) % VUELTA; antes = t; Pintado.reloj = reloj.floatValue }
            }
        }
    }
    val ahora = fotos.second
    if (ahora == null) { sinFotos(); return }
    if (Build.VERSION.SDK_INT >= 33) Pintura(fotos.first ?: ahora, ahora, { mezcla.floatValue }, { reloj.floatValue })
    else Box(Modifier.fillMaxSize().background(Negro)) { Image(remember(ahora) { ahora.asImageBitmap() }, null, Modifier.fillMaxSize().blur(40.dp), contentScale = ContentScale.Crop, alpha = .34f) }
}

/** Cada tantos segundos el movimiento vuelve al comienzo, sin salto: todas las velocidades dan vueltas completas en este rato. */
internal const val VUELTA = 628.3185f

@RequiresApi(33)
@Composable
internal fun Pintura(antes: Bitmap, ahora: Bitmap, mezcla: () -> Float, reloj: () -> Float) {
    val s = remember { RuntimeShader(LIQUIDO) }
    val p = remember { Paint() }
    fun tela(b: Bitmap) = BitmapShader(b, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    remember(antes, ahora) { s.setInputShader("antes", tela(antes)); s.setInputShader("ahora", tela(ahora)); s.setFloatUniform("foto", ahora.width.toFloat(), ahora.height.toFloat()); ahora }
    Canvas(Modifier.fillMaxSize()) {
        s.setFloatUniform("tam", size.width, size.height); s.setFloatUniform("t", reloj()); s.setFloatUniform("mezcla", mezcla())
        p.shader = s
        drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, p) }
    }
}

/** Dobla el espacio varias veces, cada vez más fino: así se hacen las vetas de la pintura. Las letras mandan: nunca queda claro. */
private const val LIQUIDO = """
uniform float2 tam; uniform float2 foto; uniform float t; uniform float mezcla;
uniform shader antes; uniform shader ahora;
float2 doblar(float2 q) {
    q += .62 * sin(q.yx * 1.7 + float2(.09, -.07) * t + float2(.3, 1.9));
    q += .40 * sin(q.yx * 2.9 + float2(-.11, .08) * t + float2(2.1, .7));
    q += .25 * sin(q.yx * 5.1 + float2(.13, .10) * t + float2(4.0, 3.3));
    q += .13 * sin(q.yx * 9.3 + float2(-.12, .15) * t + float2(1.1, 5.2));
    return q;
}
half4 main(float2 p) {
    float2 u = p / max(tam.x, tam.y);
    float2 q = doblar(u * 3.0);
    float2 m = (q / 3.0 * .62 + .2) * foto.y;
    half3 c = mix(antes.eval(m).rgb, ahora.eval(m).rgb, half(smoothstep(0.0, 1.0, mezcla)));
    float2 v = doblar(u * 3.0 + float2(.012, -.012)) - q;
    c *= half(1.0 + clamp((v.x - v.y) * 4.0, -.16, .20));
    float y = p.y / tam.y;
    float luz = .50 * smoothstep(-.12, .22, y) * (1.0 - .58 * smoothstep(.52, .78, y));
    c *= half(luz);
    half brillo = dot(c, half3(.2126, .7152, .0722));
    half tope = half(.46 * luz / .5);
    c *= min(half(1.0), tope / max(brillo, half(.001)));
    return half4(c, 1.0);
}
"""
