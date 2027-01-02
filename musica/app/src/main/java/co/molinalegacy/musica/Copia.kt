package co.molinalegacy.musica

import org.json.JSONArray
import org.json.JSONObject

/** Todo lo aprendido, para llevarlo en un archivo a otro teléfono. Las canciones no van: se reconocen por título, artista y duración. */
data class Copia(val escuchas: List<Escucha>, val favoritas: List<String>, val vetadas: List<String>, val listas: List<Pair<String, List<String>>>, val gusto: String? = null, val foto: String? = null, val sonido: String? = null, val ocultas: List<String>? = null) {
    fun aTexto(): String = JSONObject()
        .put("app", APP).put("version", 1)
        .put("escuchas", JSONArray().also { a ->
            escuchas.forEach { a.put(JSONArray().put(it.inicio).put(it.clave).put(it.escuchado).put(it.duracion).put(it.fin.name).put(it.anterior ?: JSONObject.NULL)) }
        })
        .putOpt("gusto", gusto).putOpt("foto", foto).putOpt("sonido", sonido).putOpt("ocultas", ocultas?.let { JSONArray(it) })
        .put("favoritas", JSONArray(favoritas)).put("vetadas", JSONArray(vetadas))
        .put("listas", JSONArray().also { a -> listas.forEach { (n, c) -> a.put(JSONObject().put("nombre", n).put("claves", JSONArray(c))) } })
        .toString()

    companion object {
        private const val APP = "molina-music"

        /** Falla si el archivo no es una copia completa de Molina Music, antes de tocar nada. */
        fun deTexto(texto: String): Copia {
            val o = JSONObject(texto)
            require(o.getString("app") == APP && o.getInt("version") == 1)
            fun textos(a: JSONArray) = (0 until a.length()).map { a.getString(it) }
            val e = o.getJSONArray("escuchas")
            val l = o.getJSONArray("listas")
            return Copia(
                (0 until e.length()).map { n -> e.getJSONArray(n).let { Escucha(it.getLong(0), it.getString(1), it.getLong(2), it.getLong(3), Fin.valueOf(it.getString(4)), if (it.isNull(5)) null else it.getString(5)) } },
                textos(o.getJSONArray("favoritas")), textos(o.getJSONArray("vetadas")),
                (0 until l.length()).map { n -> l.getJSONObject(n).let { it.getString("nombre") to textos(it.getJSONArray("claves")) } },
                o.optString("gusto").ifEmpty { null }, o.optString("foto").ifEmpty { null }, o.optString("sonido").ifEmpty { null }, o.optJSONArray("ocultas")?.let(::textos),
            )
        }
    }
}
