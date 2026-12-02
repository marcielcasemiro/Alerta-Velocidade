package com.marciel.alertavelocidade

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.car.app.notification.CarAppExtender
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlin.math.PI
import kotlin.math.sin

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

/**
 * Bipe tocado como "instrução de navegação": com o celular no Android Auto (ou no
 * Bluetooth do carro) sai pelos alto-falantes do carro, abaixando a música por um instante.
 */
object BipCarro {
    private const val TAXA = 22050
    private val handler = Handler(Looper.getMainLooper())

    private fun gerar(vezes: Int, freq: Double, msBip: Int, msPausa: Int): ShortArray {
        val nBip = TAXA * msBip / 1000
        val nPausa = TAXA * msPausa / 1000
        val total = vezes * (nBip + nPausa)
        val pcm = ShortArray(total)
        for (v in 0 until vezes) {
            val inicio = v * (nBip + nPausa)
            for (i in 0 until nBip) {
                // pequenas rampas no início/fim para não estalar
                val env = minOf(1.0, i / 200.0, (nBip - i) / 200.0)
                pcm[inicio + i] = (sin(2 * PI * freq * i / TAXA) * env * 0.8 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return pcm
    }

    private val somAlerta by lazy { gerar(3, 1400.0, 130, 70) }
    private val somEntrada by lazy { gerar(2, 900.0, 120, 80) }
    private val somSaida by lazy { gerar(1, 700.0, 200, 50) }

    fun alerta(ctx: Context) = tocar(ctx, somAlerta)
    fun entrada(ctx: Context) = tocar(ctx, somEntrada)
    fun saida(ctx: Context) = tocar(ctx, somSaida)

    private fun tocar(ctx: Context, pcm: ShortArray) {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val am = ctx.getSystemService(AudioManager::class.java)
            val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build()
            am.requestAudioFocus(foco)

            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(TAXA)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()

            val duracaoMs = pcm.size * 1000L / TAXA
            handler.postDelayed({
                try { track.stop() } catch (e: Exception) {}
                track.release()
                am.abandonAudioFocusRequest(foco)
            }, duracaoMs + 300)
        } catch (e: Exception) {
            // Se não der para tocar, fica só o alarme do celular.
        }
    }
}
