package com.marciel.alertavelocidade

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Liga o monitoramento automático quando o celular termina de ligar (ou após atualizar o app). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val acao = intent.action ?: return
        val ligouCelular = acao == Intent.ACTION_BOOT_COMPLETED ||
            acao == "android.intent.action.QUICKBOOT_POWERON" ||
            acao == "com.htc.intent.action.QUICKBOOT_POWERON"
        if (!ligouCelular && acao != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // O monitoramento manual não volta sozinho ao religar o celular; só o automático.
        if (ligouCelular) SpeedState.salvarManual(ctx, false)

        if (!SpeedState.auto(ctx) && !SpeedState.manual(ctx)) return
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        try {
            ctx.startForegroundService(Intent(ctx, SpeedService::class.java))
        } catch (e: Exception) {
            // Alguns aparelhos bloqueiam; o usuário pode abrir o app para ligar.
        }
    }
}
