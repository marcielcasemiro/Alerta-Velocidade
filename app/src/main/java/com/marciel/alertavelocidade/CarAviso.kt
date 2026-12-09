package com.marciel.alertavelocidade

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.car.app.notification.CarAppExtender
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Aviso de "acima do limite" na tela do carro (Android Auto), sem pedido de resposta. */
object CarAviso {
    private const val CANAL_ID = "aviso_carro_v2"
    private const val NOTIF_ID = 2

    fun criarCanal(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("aviso_carro") // canal antigo (mensagem com "Responder")
        val canal = NotificationChannel(CANAL_ID, "Aviso na tela do carro", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null) // o som é tocado pelo próprio app
            enableVibration(false)
        }
        nm.createNotificationChannel(canal)
    }

    fun mostrar(ctx: Context, kmh: Int, limite: Int) {
        val titulo = "⚠ $kmh km/h – acima do limite"
        val texto = "Limite: $limite km/h"
        val notif = NotificationCompat.Builder(ctx, CANAL_ID)
            .setSmallIcon(R.drawable.ic_speed)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .extend(
                CarAppExtender.Builder()
                    .setContentTitle(titulo)
                    .setContentText(texto)
                    .setSmallIcon(R.drawable.ic_speed)
                    .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
                    .build()
            )
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID, notif)
        } catch (e: SecurityException) {
            // Sem permissão de notificação.
        }
    }

    fun limpar(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
    }
}

