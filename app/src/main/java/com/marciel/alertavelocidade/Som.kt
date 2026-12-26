package com.marciel.alertavelocidade

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.sin

/**
 * Sons e vibração do app — só no celular.
 *
 * Por que o volume variava antes:
 *  1. Com o Bluetooth do carro conectado, o Android às vezes mandava o alarme para o carro
 *     (que podia estar em outra fonte, como rádio) em vez do alto-falante do celular.
 *     Agora o som é enviado direto para o ALTO-FALANTE DO CELULAR.
 *  2. O alto-falante "dorme" e leva uma fração de segundo para acordar; o começo de sons
 *     curtos se perdia (virava só um "ruidinho"). Agora cada som começa com uma pequena
 *     pausa silenciosa e os sons ficaram mais longos.
 *  3. O volume de ALARME do celular é subido ao máximo só enquanto o som toca e depois
 *     volta ao que estava (o despertador não muda).
 */
object Som {
    private const val TAXA = 22050
    private const val SILENCIO_INICIAL_MS = 350

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    /** Volume de alarme original, para devolver depois do som (null = não alterado). */
    private var volumeOriginal: Int? = null
    private val restaurarVolume = Runnable { devolverVolume() }

    /** Até quando o som atual está tocando (para não encavalar dois sons). */
    private var tocandoAte = 0L

    // Alerta: sirene de dois tons, repetida.
    private val somAlerta by lazy { montar(listOf(1800.0 to 160, 1300.0 to 160), repeticoes = 4, pausaMs = 0) }
    // Entrada: dois bipes subindo, duas vezes.
    private val somEntrada by lazy { montar(listOf(1000.0 to 180, 1500.0 to 220), repeticoes = 2, pausaMs = 150) }
    // Saída: dois bipes descendo, duas vezes.
    private val somSaida by lazy { montar(listOf(1500.0 to 220, 900.0 to 320), repeticoes = 2, pausaMs = 150) }

    fun iniciar(ctx: Context) { appContext = ctx.applicationContext }

    fun alerta(ctx: Context) {
        tocar(ctx, somAlerta, prioridade = true)
        vibrar(ctx, longArrayOf(0, 400, 150, 400))
    }

    fun entrada(ctx: Context) {
        tocar(ctx, somEntrada, prioridade = true)
        vibrar(ctx, longArrayOf(0, 200, 120, 200))
    }

    fun saida(ctx: Context) {
        tocar(ctx, somSaida, prioridade = true)
        vibrar(ctx, longArrayOf(0, 700))
    }

    private fun tocar(ctx: Context, pcm: ShortArray, prioridade: Boolean) {
        iniciar(ctx)
        val agora = SystemClock.elapsedRealtime()
        if (!prioridade && agora < tocandoAte) return

        val am = ctx.getSystemService(AudioManager::class.java)
        val duracaoMs = pcm.size * 1000L / TAXA
        tocandoAte = agora + duracaoMs

        subirVolumeAlarme(am)
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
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

            // Sempre no alto-falante do celular, mesmo com Bluetooth do carro conectado.
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { track.setPreferredDevice(it) }

            track.write(pcm, 0, pcm.size)
            track.setVolume(AudioTrack.getMaxVolume())
            track.play()

            handler.postDelayed({
                try { track.stop() } catch (e: Exception) {}
                track.release()
            }, duracaoMs + 300)
        } catch (e: Exception) {
            // Sem som disponível agora; fica a vibração.
        }
        handler.removeCallbacks(restaurarVolume)
        handler.postDelayed(restaurarVolume, duracaoMs + 800)
    }

    private fun subirVolumeAlarme(am: AudioManager) {
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val atual = am.getStreamVolume(AudioManager.STREAM_ALARM)
            if (volumeOriginal == null) volumeOriginal = atual
            if (atual < max) am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
        } catch (e: Exception) {
            // "Não perturbe" pode impedir mudar o volume; toca no volume atual.
        }
    }

    private fun devolverVolume() {
        val original = volumeOriginal ?: return
        volumeOriginal = null
        try {
            appContext?.getSystemService(AudioManager::class.java)
                ?.setStreamVolume(AudioManager.STREAM_ALARM, original, 0)
        } catch (e: Exception) {
        }
    }

    private fun vibrar(ctx: Context, padrao: LongArray) {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            v.vibrate(VibrationEffect.createWaveform(padrao, -1))
        } catch (e: Exception) {
        }
    }

    /** Monta o som: silêncio inicial + sequência de tons, repetida. */
    private fun montar(tons: List<Pair<Double, Int>>, repeticoes: Int, pausaMs: Int): ShortArray {
        val silencio = TAXA * SILENCIO_INICIAL_MS / 1000
        val nPausa = TAXA * pausaMs / 1000
        val porRodada = tons.sumOf { TAXA * it.second / 1000 } + nPausa
        val pcm = ShortArray(silencio + repeticoes * porRodada)
        var pos = silencio
        repeat(repeticoes) {
            for ((freq, ms) in tons) {
                val n = TAXA * ms / 1000
                escreverTom(pcm, pos, n, freq)
                pos += n
            }
            pos += nPausa
        }
        return pcm
    }

    /** Tom com bordas suaves (sem estalo) e quase no volume máximo. */
    private fun escreverTom(pcm: ShortArray, inicio: Int, n: Int, freq: Double) {
        for (i in 0 until n) {
            val env = minOf(1.0, i / 150.0, (n - i) / 150.0)
            pcm[inicio + i] = (sin(2 * PI * freq * i / TAXA) * env * 0.95 * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
