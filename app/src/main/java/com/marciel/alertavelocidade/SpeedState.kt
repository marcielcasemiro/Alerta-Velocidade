package com.marciel.alertavelocidade

import android.content.Context
import android.location.Location

/** Estado compartilhado entre as telas e o serviço (tudo roda na thread principal). */
object SpeedState {
    private const val PREFS = "alerta_prefs"
    private const val KEY_LIMITE = "limite"
    private const val KEY_MANUAL = "manual"
    private const val KEY_AUTO = "auto"

    /** O serviço de GPS está rodando. */
    var rodando = false
        set(value) { field = value; notificar() }

    /** Velocidade atual em km/h, ou null se ainda não há sinal de GPS. */
    var velocidade: Float? = null
        set(value) { field = value; notificar() }

    /** Trecho em que o carro está agora (alerta automático ligado), ou null. */
    var trechoAtivo: Trecho? = null
        set(value) { field = value; notificar() }

    /** Última posição recebida do GPS (usada no botão "Usar minha posição"). */
    var ultimaLocalizacao: Location? = null

    /** Telas que querem saber quando algo muda (tela do celular e tela do carro). */
    val ouvintes = mutableSetOf<() -> Unit>()

    private fun notificar() { ouvintes.toList().forEach { it() } }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun limite(ctx: Context): Int = prefs(ctx).getInt(KEY_LIMITE, 60)
    fun salvarLimite(ctx: Context, valor: Int) { prefs(ctx).edit().putInt(KEY_LIMITE, valor).apply() }

    /** Monitoramento manual (botão Iniciar/Parar), usa o limite manual. */
    fun manual(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_MANUAL, false)
    fun salvarManual(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean(KEY_MANUAL, v).apply() }

    /** Modo automático por trechos (também liga sozinho quando o celular é ligado). */
    fun auto(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_AUTO, false)
    fun salvarAuto(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean(KEY_AUTO, v).apply() }

    /** Trecho em que o carro estava, guardado para continuar valendo se o celular reiniciar. */
    fun trechoSalvo(ctx: Context): Long = prefs(ctx).getLong("trecho_ativo", -1L)
    fun salvarTrecho(ctx: Context, id: Long?) { prefs(ctx).edit().putLong("trecho_ativo", id ?: -1L).apply() }

    /** Limite que vale agora: o do trecho, senão o manual (se ligado), senão nenhum. */
    fun limiteEfetivo(ctx: Context): Int? =
        trechoAtivo?.limite ?: if (manual(ctx)) limite(ctx) else null
}
