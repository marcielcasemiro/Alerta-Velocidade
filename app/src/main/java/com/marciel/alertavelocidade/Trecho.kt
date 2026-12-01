package com.marciel.alertavelocidade

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Trecho de rua: o alerta liga ao chegar no início e desliga ao chegar no fim. */
data class Trecho(
    val id: Long,
    val nome: String,
    val latIni: Double,
    val lonIni: Double,
    val latFim: Double,
    val lonFim: Double,
    val limite: Int,
)

object TrechoStore {
    private const val PREFS = "alerta_prefs"
    private const val KEY = "trechos"

    fun listar(ctx: Context): List<Trecho> {
        val json = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Trecho(
                    o.getLong("id"), o.getString("nome"),
                    o.getDouble("latIni"), o.getDouble("lonIni"),
                    o.getDouble("latFim"), o.getDouble("lonFim"),
                    o.getInt("limite"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun gravar(ctx: Context, lista: List<Trecho>) {
        val arr = JSONArray()
        lista.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id).put("nome", t.nome)
                    .put("latIni", t.latIni).put("lonIni", t.lonIni)
                    .put("latFim", t.latFim).put("lonFim", t.lonFim)
                    .put("limite", t.limite)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Trechos que já vêm cadastrados na primeira vez que o app abre (podem ser editados ou excluídos). */
    fun cadastrarIniciais(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("iniciais_v2", false)) return
        salvar(ctx, Trecho(1L, "Condomínio", -22.5429268, -47.4136052, -22.5426825, -47.4142462, 28))
        prefs.edit().putBoolean("iniciais_v1", true).putBoolean("iniciais_v2", true).apply()
    }

    fun salvar(ctx: Context, trecho: Trecho) {
        val lista = listar(ctx).filter { it.id != trecho.id } + trecho
        gravar(ctx, lista)
    }

    fun excluir(ctx: Context, id: Long) {
        gravar(ctx, listar(ctx).filter { it.id != id })
    }

    /**
     * Lê uma coordenada colada do Google Maps, ex.: "-23.550520, -46.633308".
     * Também funciona com links que tenham a coordenada dentro.
     */
    fun lerCoordenada(texto: String): Pair<Double, Double>? {
        val numeros = Regex("-?\\d{1,3}\\.\\d+").findAll(texto.replace('−', '-')).map { it.value.toDouble() }.toList()
        if (numeros.size < 2) return null
        val lat = numeros[0]
        val lon = numeros[1]
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    fun formatar(lat: Double, lon: Double): String = String.format(Locale.US, "%.6f, %.6f", lat, lon)
}
