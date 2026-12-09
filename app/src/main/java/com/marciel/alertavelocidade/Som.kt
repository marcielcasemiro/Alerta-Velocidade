package com.marciel.alertavelocidade

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/**
 * Todos os sons do app.
 *
 * - No celular: toca como ALARME, com o volume de alarme subido ao máximo só durante o bipe
 *   (depois volta ao que estava). Assim toca alto mesmo com o volume do celular baixo.
 * - No carro: se o celular estiver ligado ao som do carro (Bluetooth/USB), toca também como
 *   "instrução de navegação", que sai nos alto-falantes do carro.
 */
object Som {
    private const val TAXA = 22050
    private val handler = Handler(Looper.getMainLooper())

    /** Volume de alarme original, para devolver depois do bipe (null = não alterado). */
    private var volumeOriginal: Int? = null
    private val restaurarVolume = Runnable { devolverVolume() }

    // Alerta: dois tons alternados, bem chamativo (tipo sirene curta).
    private val somAlerta by lazy { sirene(repeticoes = 3) }
    private val somEntrada by lazy { bipes(2, 1000.0, 150, 90) }
    private val somSaida by lazy { bipes(1, 750.0, 300, 50) }

    fun alerta(ctx: Context) = tocarTudo(ctx, somAlerta)
    fun entrada(ctx: Context) = tocarTudo(ctx, somEntrada)
    fun saida(ctx: Context) = tocarTudo(ctx, somSaida)

    private fun tocarTudo(ctx: Context, pcm: ShortArray) {
        val am = ctx.getSystemService(AudioManager::class.java)
        tocarNoCelular(am, pcm)
        if (ligadoNoCarro(am)) tocarNoCarro(am, pcm)
    }

    private fun tocarNoCelular(am: AudioManager, pcm: ShortArray) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        subirVolumeAlarme(am)
        val duracao = tocar(am, pcm, attrs, pedirFoco = false)
        handler.removeCallbacks(restaurarVolume)
        handler.postDelayed(restaurarVolume, duracao + 500)
    }

    private fun tocarNoCarro(am: AudioManager, pcm: ShortArray) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        tocar(am, pcm, attrs, pedirFoco = true)
    }

    /** O celular está mandando som para o carro (Bluetooth de mídia ou USB)? */
    private fun ligadoNoCarro(am: AudioManager): Boolean =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_BUS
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
            val am = appContext?.getSystemService(AudioManager::class.java) ?: return
            am.setStreamVolume(AudioManager.STREAM_ALARM, original, 0)
        } catch (e: Exception) {
        }
    }

    /** Contexto do app, para devolver o volume depois. */
    private var appContext: Context? = null
    fun iniciar(ctx: Context) { appContext = ctx.applicationContext }

    /** Toca o som e devolve a duração em ms. */
    private fun tocar(am: AudioManager, pcm: ShortArray, attrs: AudioAttributes, pedirFoco: Boolean): Long {
        val duracaoMs = pcm.size * 1000L / TAXA
        try {
            val foco = if (pedirFoco) {
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                    .also { am.requestAudioFocus(it) }
            } else null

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
            track.setVolume(AudioTrack.getMaxVolume())
            track.play()

            handler.postDelayed({
                try { track.stop() } catch (e: Exception) {}
                track.release()
                foco?.let { am.abandonAudioFocusRequest(it) }
            }, duracaoMs + 300)
        } catch (e: Exception) {
            // Sem som disponível agora.
        }
        return duracaoMs
    }

    private fun bipes(vezes: Int, freq: Double, msBip: Int, msPausa: Int): ShortArray {
        val nBip = TAXA * msBip / 1000
        val nPausa = TAXA * msPausa / 1000
        val pcm = ShortArray(vezes * (nBip + nPausa))
        for (v in 0 until vezes) {
            escreverTom(pcm, v * (nBip + nPausa), nBip, freq)
        }
        return pcm
    }

    private fun sirene(repeticoes: Int): ShortArray {
        val n = TAXA * 150 / 1000
        val pcm = ShortArray(repeticoes * 2 * n)
        for (r in 0 until repeticoes) {
            escreverTom(pcm, (2 * r) * n, n, 1800.0)
            escreverTom(pcm, (2 * r + 1) * n, n, 1300.0)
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
