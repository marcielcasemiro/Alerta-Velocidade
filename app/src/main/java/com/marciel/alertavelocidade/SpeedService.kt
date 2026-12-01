package com.marciel.alertavelocidade

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.roundToInt

class SpeedService : Service(), LocationListener {

    private lateinit var locationManager: LocationManager
    private var tone: ToneGenerator? = null
    private var ultimoAlerta = 0L
    private var ultimaLocalizacao: Location? = null
    private var intervaloGps = 0L

    /** Menor distância até o fim do trecho desde que entrou (para saber se está indo embora). */
    private var menorDistanciaFim = Float.MAX_VALUE

    /** Trecho encerrado à mão: não religa até o carro se afastar do início dele. */
    private var trechoIgnorado: Trecho? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        criarCanal()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        tone = try { ToneGenerator(AudioManager.STREAM_ALARM, 100) } catch (e: RuntimeException) { null }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Precisa ser chamado logo no início, sempre que o serviço é iniciado.
        val notif = montarNotificacao(textoNotificacao())
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        if (intent?.action == ACTION_ENCERRAR_TRECHO) {
            SpeedState.trechoAtivo?.let { trechoIgnorado = it }
            sairDoTrecho()
        }

        if (!SpeedState.manual(this) && !SpeedState.auto(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!SpeedState.auto(this) && SpeedState.trechoAtivo != null) sairDoTrecho()

        if (intervaloGps == 0L && !ligarGps(INTERVALO_RAPIDO)) {
            stopSelf()
            return START_NOT_STICKY
        }

        SpeedState.rodando = true
        atualizarNotificacao()
        return START_STICKY
    }

    override fun onDestroy() {
        locationManager.removeUpdates(this)
        tone?.release()
        tone = null
        SpeedState.rodando = false
        SpeedState.velocidade = null
        SpeedState.trechoAtivo = null
        super.onDestroy()
    }

    private fun ligarGps(intervalo: Long): Boolean = try {
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER, intervalo, 0f, this, Looper.getMainLooper()
        )
        intervaloGps = intervalo
        true
    } catch (e: SecurityException) {
        false
    } catch (e: IllegalArgumentException) {
        false
    }

    override fun onLocationChanged(location: Location) {
        val kmh = calcularKmh(location)
        val anterior = ultimaLocalizacao
        ultimaLocalizacao = location
        SpeedState.ultimaLocalizacao = location

        verificarTrechos(anterior, location, kmh)
        ajustarIntervaloGps(location)

        SpeedState.velocidade = kmh
        atualizarNotificacao()

        val limite = SpeedState.limiteEfetivo(this)
        if (limite != null && kmh >= limite) alertar()
    }

    /** Liga o trecho ao chegar no início e desliga ao chegar no fim. */
    private fun verificarTrechos(anterior: Location?, loc: Location, kmh: Float) {
        if (!SpeedState.auto(this)) {
            if (SpeedState.trechoAtivo != null) sairDoTrecho()
            return
        }

        trechoIgnorado?.let {
            if (distancia(loc, it.latIni, it.lonIni) > raioDo(it) * 3) trechoIgnorado = null
        }

        val ativo = SpeedState.trechoAtivo
        if (ativo != null) {
            val dFim = distancia(loc, ativo.latFim, ativo.lonFim)
            menorDistanciaFim = min(menorDistanciaFim, dFim)
            when {
                // Chegou (ou passou direto) pelo ponto final.
                distanciaAoCaminho(anterior, loc, ativo.latFim, ativo.lonFim) <= raioDo(ativo) -> {
                    sairDoTrecho(); bipCurto(ToneGenerator.TONE_PROP_ACK)
                }
                // Está se afastando do final (pegou outro caminho ou passou no sentido contrário).
                dFim > menorDistanciaFim + margemSaida(ativo) -> {
                    sairDoTrecho(); bipCurto(ToneGenerator.TONE_PROP_ACK)
                }
            }
            return
        }

        val novo = TrechoStore.listar(this).firstOrNull {
            it.id != trechoIgnorado?.id &&
                distanciaAoCaminho(anterior, loc, it.latIni, it.lonIni) <= raioDo(it) &&
                !indoNoSentidoContrario(loc, kmh, it)
        } ?: return
        SpeedState.trechoAtivo = novo
        menorDistanciaFim = distancia(loc, novo.latFim, novo.lonFim)
        bipCurto(ToneGenerator.TONE_PROP_BEEP2)
    }

    private fun sairDoTrecho() {
        SpeedState.trechoAtivo = null
        menorDistanciaFim = Float.MAX_VALUE
    }

    /** Longe de qualquer trecho, lê o GPS com menos frequência para economizar bateria. */
    private fun ajustarIntervaloGps(loc: Location) {
        val perto = SpeedState.manual(this) || SpeedState.trechoAtivo != null ||
            TrechoStore.listar(this).any { distancia(loc, it.latIni, it.lonIni) < DISTANCIA_PERTO_METROS }
        val desejado = if (perto) INTERVALO_RAPIDO else INTERVALO_LENTO
        if (desejado != intervaloGps) ligarGps(desejado)
    }

    /** Raio em volta do início/fim: menor em trechos curtos, para os dois círculos não se encostarem. */
    private fun raioDo(t: Trecho): Float = (comprimento(t) / 3f).coerceIn(RAIO_MIN_METROS, RAIO_METROS)

    private fun margemSaida(t: Trecho): Float = (comprimento(t) / 2f).coerceIn(100f, MARGEM_SAIDA_METROS)

    private fun comprimento(t: Trecho): Float {
        val r = FloatArray(1)
        Location.distanceBetween(t.latIni, t.lonIni, t.latFim, t.lonFim, r)
        return r[0]
    }

    /** Ao chegar no início andando claramente para o lado oposto ao fim, não liga o trecho. */
    private fun indoNoSentidoContrario(loc: Location, kmh: Float, t: Trecho): Boolean {
        if (!loc.hasBearing() || kmh < 8f) return false
        val r = FloatArray(2)
        Location.distanceBetween(loc.latitude, loc.longitude, t.latFim, t.lonFim, r)
        var dif = abs(loc.bearing - r[1]) % 360f
        if (dif > 180f) dif = 360f - dif
        return dif > 120f
    }

    /**
     * Distância do ponto até o caminho feito entre a leitura anterior e a atual do GPS.
     * Assim o ponto é detectado mesmo se o carro "pular" por cima dele entre duas leituras.
     */
    private fun distanciaAoCaminho(anterior: Location?, atual: Location, lat: Double, lon: Double): Float {
        val dAtual = distancia(atual, lat, lon)
        if (anterior == null) return dAtual
        val segundos = (atual.elapsedRealtimeNanos - anterior.elapsedRealtimeNanos) / 1e9
        if (segundos > 10 || atual.distanceTo(anterior) > 300f) return dAtual

        val mLat = 111_320.0
        val mLon = 111_320.0 * cos(Math.toRadians(lat))
        val ax = (anterior.longitude - lon) * mLon
        val ay = (anterior.latitude - lat) * mLat
        val dx = (atual.longitude - lon) * mLon - ax
        val dy = (atual.latitude - lat) * mLat - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 < 1e-6) 1.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val px = ax + t * dx
        val py = ay + t * dy
        return min(dAtual, sqrt(px * px + py * py).toFloat())
    }

    private fun distancia(loc: Location, lat: Double, lon: Double): Float {
        val r = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, lat, lon, r)
        return r[0]
    }

    /** Usa a velocidade informada pelo GPS; se não houver, calcula pela distância entre leituras. */
    private fun calcularKmh(atual: Location): Float {
        if (atual.hasSpeed()) return atual.speed * 3.6f
        val anterior = ultimaLocalizacao ?: return 0f
        val segundos = (atual.elapsedRealtimeNanos - anterior.elapsedRealtimeNanos) / 1e9f
        if (segundos <= 0f) return SpeedState.velocidade ?: 0f
        return atual.distanceTo(anterior) / segundos * 3.6f
    }

    private fun alertar() {
        val agora = SystemClock.elapsedRealtime()
        if (agora - ultimoAlerta < INTERVALO_ALERTA_MS) return
        ultimoAlerta = agora

        tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)

        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
    }

    /** Bip curto ao entrar (dois bips) e ao sair (um bip) de um trecho. */
    private fun bipCurto(tipo: Int) {
        tone?.startTone(tipo, 400)
    }

    private fun textoNotificacao(): String {
        val v = SpeedState.velocidade?.roundToInt()
        val vel = if (v == null) "procurando GPS…" else "$v km/h"
        val trecho = SpeedState.trechoAtivo
        return when {
            trecho != null -> "${trecho.nome}: $vel (limite ${trecho.limite})"
            SpeedState.manual(this) -> "$vel (limite ${SpeedState.limite(this)})"
            else -> "Aguardando chegar em um trecho · $vel"
        }
    }

    private fun atualizarNotificacao() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, montarNotificacao(textoNotificacao()))
    }

    private fun criarCanal() {
        val canal = NotificationChannel(CANAL_ID, "Monitoramento de velocidade", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    private fun montarNotificacao(texto: String): Notification {
        val abrir = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Builder(this, CANAL_ID)
            .setSmallIcon(R.drawable.ic_speed)
            .setContentTitle("Alerta Velocidade")
            .setContentText(texto)
            .setContentIntent(abrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (SpeedState.trechoAtivo != null) {
            val encerrar = PendingIntent.getForegroundService(
                this, 1, Intent(this, SpeedService::class.java).setAction(ACTION_ENCERRAR_TRECHO),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(Notification.Action.Builder(null, "Encerrar trecho", encerrar).build())
        }
        return builder.build()
    }

    // Necessários em Android < 10 (métodos abstratos nas versões antigas).
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {
        SpeedState.velocidade = null
        atualizarNotificacao()
    }

    companion object {
        const val ACTION_ENCERRAR_TRECHO = "com.marciel.alertavelocidade.ENCERRAR_TRECHO"
        private const val CANAL_ID = "velocidade"
        private const val NOTIF_ID = 1
        private const val INTERVALO_ALERTA_MS = 3000L
        private const val INTERVALO_RAPIDO = 1000L
        private const val INTERVALO_LENTO = 5000L

        /** Distância do ponto de início/fim para considerar que chegou nele. */
        private const val RAIO_METROS = 50f
        private const val RAIO_MIN_METROS = 15f
        private const val MARGEM_SAIDA_METROS = 500f
        private const val DISTANCIA_PERTO_METROS = 2000f
    }
}
