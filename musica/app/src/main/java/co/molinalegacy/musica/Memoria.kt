package co.molinalegacy.musica

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE
import android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class Lista(val id: Long, val nombre: String, val claves: List<String>)
data class Resumen(val escuchas: Int, val tiempo: Long, val saltos: Int, val masEscuchadas: List<Pair<String, Int>>, val recientes: List<String>)

/** Todo lo que la app recuerda: escuchas, favoritas y listas. Vive solo en este teléfono. */
class Memoria(ctx: Context, nombre: String? = "memoria.db") : SQLiteOpenHelper(ctx, nombre, null, 2) {
    /** Sube con cada cambio para que las pantallas se refresquen. */
    val version = MutableStateFlow(0)

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE escucha(inicio INTEGER PRIMARY KEY, clave TEXT NOT NULL, escuchado INTEGER NOT NULL, duracion INTEGER NOT NULL, fin TEXT NOT NULL, anterior TEXT, cuenta INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX escucha_clave ON escucha(clave)")
        db.execSQL("CREATE TABLE favorita(clave TEXT PRIMARY KEY, cuando INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE lista(id INTEGER PRIMARY KEY AUTOINCREMENT, nombre TEXT NOT NULL)")
        db.execSQL("CREATE TABLE en_lista(lista INTEGER NOT NULL REFERENCES lista(id) ON DELETE CASCADE, clave TEXT NOT NULL, puesto INTEGER PRIMARY KEY AUTOINCREMENT, UNIQUE(lista, clave))")
        crearVetada(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, antes: Int, despues: Int) { if (antes < 2) crearVetada(db) }

    private fun crearVetada(db: SQLiteDatabase) = db.execSQL("CREATE TABLE vetada(clave TEXT PRIMARY KEY, cuando INTEGER NOT NULL)")

    private fun cambio() = version.update { it + 1 }

    fun guardar(e: Escucha) { escribir(e); cambio() }

    private fun escribir(e: Escucha) {
        writableDatabase.insertWithOnConflict("escucha", null, ContentValues().apply {
            put("inicio", e.inicio); put("clave", e.clave); put("escuchado", e.escuchado); put("duracion", e.duracion)
            put("fin", e.fin.name); put("anterior", e.anterior); put("cuenta", if (e.cuenta) 1 else 0)
        }, CONFLICT_REPLACE)
    }

    fun favoritas(): List<String> = claves("SELECT clave FROM favorita ORDER BY cuando DESC")

    fun marcarFavoritas(claves: List<String>) = todas { claves.forEach { marcar("favorita", it, true) } }

    fun marcarFavorita(clave: String, si: Boolean) { marcar("favorita", clave, si); cambio() }

    /** Las que no quiere en las sugerencias. */
    fun vetadas(): List<String> = claves("SELECT clave FROM vetada ORDER BY cuando DESC")

    fun vetar(clave: String, si: Boolean) { marcar("vetada", clave, si); cambio() }

    private fun marcar(tabla: String, clave: String, si: Boolean) {
        if (si) writableDatabase.insertWithOnConflict(tabla, null, ContentValues().apply { put("clave", clave); put("cuando", System.currentTimeMillis()) }, CONFLICT_IGNORE)
        else writableDatabase.delete(tabla, "clave=?", arrayOf(clave))
    }

    fun escuchas(desde: Long = 0): List<Escucha> =
        readableDatabase.rawQuery("SELECT inicio, clave, escuchado, duracion, fin, anterior FROM escucha WHERE inicio >= $desde ORDER BY inicio", null).use { f ->
            buildList { while (f.moveToNext()) add(Escucha(f.getLong(0), f.getString(1), f.getLong(2), f.getLong(3), Fin.valueOf(f.getString(4)), f.getString(5))) }
        }

    fun copiar() = Copia(escuchas(), favoritas(), vetadas(), listas().map { it.nombre to it.claves })

    /** Suma la copia a lo que ya hay: no borra nada, y recuperar dos veces no duplica. */
    fun recuperar(c: Copia) = todas {
        c.escuchas.forEach(::escribir)
        c.favoritas.asReversed().forEach { marcar("favorita", it, true) }
        c.vetadas.asReversed().forEach { marcar("vetada", it, true) }
        c.listas.forEach { (nombre, claves) ->
            val id = listas().firstOrNull { it.nombre == nombre }?.id ?: writableDatabase.insertOrThrow("lista", null, ContentValues().apply { put("nombre", nombre) })
            claves.forEach { enLista(id, it) }
        }
    }

    fun listas(): List<Lista> = readableDatabase.rawQuery("SELECT id, nombre FROM lista ORDER BY nombre COLLATE NOCASE", null).use { f ->
        buildList { while (f.moveToNext()) add(Lista(f.getLong(0), f.getString(1), claves("SELECT clave FROM en_lista WHERE lista=${f.getLong(0)} ORDER BY puesto"))) }
    }

    fun crearLista(nombre: String): Long =
        writableDatabase.insertOrThrow("lista", null, ContentValues().apply { put("nombre", nombre.trim()) }).also { cambio() }

    fun renombrarLista(id: Long, nombre: String) {
        writableDatabase.update("lista", ContentValues().apply { put("nombre", nombre.trim()) }, "id=?", arrayOf("$id")); cambio()
    }

    fun borrarLista(id: Long) { writableDatabase.delete("lista", "id=?", arrayOf("$id")); cambio() }

    fun agregar(lista: Long, claves: List<String>) = todas { claves.forEach { enLista(lista, it) } }

    private fun enLista(lista: Long, clave: String) {
        writableDatabase.insertWithOnConflict("en_lista", null, ContentValues().apply { put("lista", lista); put("clave", clave) }, CONFLICT_IGNORE)
    }

    fun quitar(lista: Long, claves: List<String>) = todas { claves.forEach { writableDatabase.delete("en_lista", "lista=? AND clave=?", arrayOf("$lista", it)) } }

    /** Todo o nada, y un solo aviso a las pantallas. */
    private fun todas(accion: () -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try { accion(); db.setTransactionSuccessful() } finally { db.endTransaction() }
        cambio()
    }

    fun resumen(): Resumen {
        val (escuchas, tiempo, saltos) = readableDatabase.rawQuery("SELECT TOTAL(cuenta), TOTAL(escuchado), TOTAL(fin='SALTO' AND cuenta=0) FROM escucha", null).use { f ->
            f.moveToFirst(); Triple(f.getInt(0), f.getLong(1), f.getInt(2))
        }
        val mas = readableDatabase.rawQuery("SELECT clave, SUM(cuenta) n FROM escucha GROUP BY clave HAVING n > 0 ORDER BY n DESC, MAX(inicio) DESC LIMIT 50", null).use { f ->
            buildList { while (f.moveToNext()) add(f.getString(0) to f.getInt(1)) }
        }
        return Resumen(escuchas, tiempo, saltos, mas, claves("SELECT clave FROM escucha GROUP BY clave ORDER BY MAX(inicio) DESC LIMIT 50"))
    }

    private fun claves(sql: String): List<String> = readableDatabase.rawQuery(sql, null).use { f -> buildList { while (f.moveToNext()) add(f.getString(0)) } }

    companion object {
        @Volatile private var unica: Memoria? = null
        fun de(ctx: Context) = unica ?: synchronized(this) { unica ?: Memoria(ctx.applicationContext).also { unica = it } }
    }
}
