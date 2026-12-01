package com.marciel.alertavelocidade

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat

/**
 * Mostra os avisos na tela do carro pelo Android Auto.
 * O Android Auto só exibe notificações de apps de mensagem, então o aviso
 * é enviado como uma "mensagem" do Alerta Velocidade.
 */
object CarAviso {
    private const val CANAL_ID = "aviso_carro"
    private const val NOTIF_ID = 2
    private const val KEY_RESPOSTA = "resposta"

    fun criarCanal(ctx: Context) {
        val canal = NotificationChannel(CANAL_ID, "Avisos na tela do carro", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos de velocidade mostrados no Android Auto"
            setSound(null, null) // o app já toca o próprio alarme
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    fun mostrar(ctx: Context, texto: String) {
        val eu = Person.Builder()
            .setName("Eu")
            .setKey("eu")
            .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_speed))
            .build()
        val app = Person.Builder()
            .setName("Alerta Velocidade")
            .setKey("alerta_velocidade")
            .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_speed))
            .build()

        val estilo = NotificationCompat.MessagingStyle(eu)
            .setConversationTitle("Alerta Velocidade")
            .setGroupConversation(false)
            .addMessage(texto, System.currentTimeMillis(), app)

        // O Android Auto exige as ações "responder" e "marcar como lida".
        val responder = PendingIntent.getBroadcast(
            ctx, 10, Intent(ctx, CarAcaoReceiver::class.java).setAction(CarAcaoReceiver.RESPONDER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val acaoResponder = NotificationCompat.Action.Builder(R.drawable.ic_speed, "Responder", responder)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .addRemoteInput(RemoteInput.Builder(KEY_RESPOSTA).setLabel("Responder").build())
            .build()

        val lida = PendingIntent.getBroadcast(
            ctx, 11, Intent(ctx, CarAcaoReceiver::class.java).setAction(CarAcaoReceiver.LIDA),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acaoLida = NotificationCompat.Action.Builder(R.drawable.ic_speed, "Marcar como lida", lida)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        val notif = NotificationCompat.Builder(ctx, CANAL_ID)
            .setSmallIcon(R.drawable.ic_speed)
            .setStyle(estilo)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(acaoResponder)
            .addInvisibleAction(acaoLida)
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

/** Recebe "responder" e "marcar como lida" do Android Auto: só apaga o aviso. */
class CarAcaoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        CarAviso.limpar(ctx)
    }

    companion object {
        const val RESPONDER = "com.marciel.alertavelocidade.CARRO_RESPONDER"
        const val LIDA = "com.marciel.alertavelocidade.CARRO_LIDA"
    }
}
