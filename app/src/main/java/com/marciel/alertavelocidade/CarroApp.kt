package com.marciel.alertavelocidade

import android.content.Intent
import android.os.SystemClock
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlin.math.roundToInt

/** Tela do app no multimídia do carro (Android Auto): mostra a velocidade e o limite. */
class CarroAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    @Suppress("DEPRECATION")
    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = VelocidadeScreen(carContext)
    }
}

class VelocidadeScreen(ctx: CarContext) : Screen(ctx) {

    private var ultimoResumo = ""
    private var ultimaAtualizacao = 0L
    private val ouvinte: () -> Unit = { talvezAtualizar() }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                SpeedState.ouvintes.add(ouvinte)
                invalidate()
            }

            override fun onStop(owner: LifecycleOwner) {
                SpeedState.ouvintes.remove(ouvinte)
            }
        })
    }

    private fun resumo(): String {
        val v = SpeedState.velocidade?.roundToInt()
        return "${SpeedState.rodando}|$v|${SpeedState.limiteEfetivo(carContext)}|${SpeedState.trechoAtivo?.id}"
    }

    private fun talvezAtualizar() {
        val agora = SystemClock.elapsedRealtime()
        if (resumo() != ultimoResumo && agora - ultimaAtualizacao >= 1000) {
            ultimaAtualizacao = agora
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        ultimoResumo = resumo()
        val v = SpeedState.velocidade
        val limite = SpeedState.limiteEfetivo(carContext)
        val acima = SpeedState.rodando && v != null && limite != null && v >= limite
        val trecho = SpeedState.trechoAtivo

        val velocidade = when {
            !SpeedState.rodando -> "Monitoramento desligado"
            v == null -> "Procurando sinal de GPS…"
            acima -> "⚠ ${v.roundToInt()} km/h – ACIMA DO LIMITE"
            else -> "${v.roundToInt()} km/h"
        }
        val onde = when {
            trecho != null -> "Trecho: ${trecho.nome}"
            SpeedState.manual(carContext) -> "Modo manual"
            else -> "Fora dos trechos"
        }

        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle(velocidade).addText("Velocidade atual").build())
            .addRow(
                Row.Builder()
                    .setTitle(if (limite != null) "Limite: $limite km/h" else "Sem limite agora")
                    .addText(onde)
                    .build()
            )
            .build()

        return PaneTemplate.Builder(pane)
            .setTitle("Alerta Velocidade")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}
