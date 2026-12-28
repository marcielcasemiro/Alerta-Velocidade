package com.marciel.alertavelocidade

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var txtSpeed: TextView
    private lateinit var txtLimite: TextView
    private lateinit var txtStatus: TextView
    private lateinit var txtTrecho: TextView
    private lateinit var btnIniciar: Button
    private lateinit var btnEncerrarTrecho: Button
    private lateinit var swAuto: Switch
    private var atualizandoTela = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Com o app aberto, os botões de volume ajustam o volume do alerta (volume de alarme).
        volumeControlStream = android.media.AudioManager.STREAM_ALARM
        TrechoStore.cadastrarIniciais(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        root = findViewById(R.id.root)
        txtSpeed = findViewById(R.id.txtSpeed)
        txtLimite = findViewById(R.id.txtLimite)
        txtStatus = findViewById(R.id.txtStatus)
        txtTrecho = findViewById(R.id.txtTrecho)
        btnIniciar = findViewById(R.id.btnIniciar)
        btnEncerrarTrecho = findViewById(R.id.btnEncerrarTrecho)
        swAuto = findViewById(R.id.swAuto)

        findViewById<Button>(R.id.btnMenos).setOnClickListener { mudarLimite(-5) }
        findViewById<Button>(R.id.btnMais).setOnClickListener { mudarLimite(+5) }
        Som.iniciar(this)
        // Toca os três sons em sequência: entrada, alerta e saída.
        findViewById<Button>(R.id.btnTestarSom).setOnClickListener {
            val h = android.os.Handler(mainLooper)
            Toast.makeText(this, "Entrada… alerta… saída", Toast.LENGTH_SHORT).show()
            Som.entrada(this)
            h.postDelayed({ Som.alerta(this) }, 2000)
            h.postDelayed({ Som.saida(this) }, 4500)
        }
        findViewById<Button>(R.id.btnTrechos).setOnClickListener {
            startActivity(Intent(this, TrechosActivity::class.java))
        }

        btnIniciar.setOnClickListener {
            if (SpeedState.manual(this)) {
                SpeedState.salvarManual(this, false)
                sincronizarServico()
                atualizarTela()
            } else {
                pedirPermissoes(REQ_MANUAL)
            }
        }

        btnEncerrarTrecho.setOnClickListener {
            startForegroundService(
                Intent(this, SpeedService::class.java).setAction(SpeedService.ACTION_ENCERRAR_TRECHO)
            )
        }

        swAuto.setOnCheckedChangeListener { _, ligado ->
            if (atualizandoTela) return@setOnCheckedChangeListener
            if (ligado) {
                if (TrechoStore.listar(this).isEmpty()) {
                    Toast.makeText(this, "Cadastre um trecho em \"Meus trechos\".", Toast.LENGTH_LONG).show()
                }
                pedirPermissoes(REQ_AUTO)
            } else {
                SpeedState.salvarAuto(this, false)
                SpeedState.salvarTrecho(this, null)
                SpeedState.trechoAtivo = null
                sincronizarServico()
                atualizarTela()
            }
        }
    }

    private val ouvinte: () -> Unit = { atualizarTela() }

    override fun onStart() {
        super.onStart()
        SpeedState.ouvintes.add(ouvinte)
        // Se o modo automático estava ligado mas o serviço não está rodando, liga de novo.
        if ((SpeedState.auto(this) || SpeedState.manual(this)) && !SpeedState.rodando && temLocalizacao()) {
            sincronizarServico()
        }
        atualizarTela()
    }

    override fun onStop() {
        super.onStop()
        SpeedState.ouvintes.remove(ouvinte)
    }

    private fun mudarLimite(delta: Int) {
        val novo = (SpeedState.limite(this) + delta).coerceIn(10, 200)
        SpeedState.salvarLimite(this, novo)
        atualizarTela()
    }

    private fun atualizarTela() {
        atualizandoTela = true
        txtLimite.text = SpeedState.limite(this).toString()
        swAuto.isChecked = SpeedState.auto(this)
        atualizandoTela = false

        val v = SpeedState.velocidade
        txtSpeed.text = if (SpeedState.rodando && v != null) v.roundToInt().toString() else "--"

        val trecho = SpeedState.trechoAtivo
        if (trecho != null) {
            txtTrecho.text = "${trecho.nome} · limite ${trecho.limite} km/h"
            txtTrecho.visibility = View.VISIBLE
            btnEncerrarTrecho.visibility = View.VISIBLE
        } else {
            txtTrecho.visibility = View.GONE
            btnEncerrarTrecho.visibility = View.GONE
        }

        val limite = SpeedState.limiteEfetivo(this)
        val acima = SpeedState.rodando && v != null && limite != null && v >= limite
        root.setBackgroundColor(if (acima) Color.parseColor("#FFB71C1C") else Color.parseColor("#FF121212"))

        txtStatus.text = when {
            !SpeedState.rodando -> "Parado"
            v == null -> "Procurando sinal de GPS…"
            acima -> "ACIMA DO LIMITE!"
            trecho != null -> "Dentro do trecho"
            SpeedState.manual(this) -> "Monitorando (manual)"
            else -> "Aguardando chegar em um trecho"
        }
        btnIniciar.text = if (SpeedState.manual(this)) "Parar manual" else "Iniciar manual"
    }

    private fun temLocalizacao() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pedirPermissoes(req: Int) {
        val faltando = mutableListOf<String>()
        if (!temLocalizacao()) {
            faltando += Manifest.permission.ACCESS_FINE_LOCATION
            faltando += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            faltando += Manifest.permission.POST_NOTIFICATIONS
        }
        if (faltando.isEmpty()) permissoesOk(req) else requestPermissions(faltando.toTypedArray(), req)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQ_MANUAL, REQ_AUTO -> {
                if (temLocalizacao()) {
                    permissoesOk(requestCode)
                } else {
                    Toast.makeText(this, "Sem permissão de localização o app não consegue medir a velocidade.", Toast.LENGTH_LONG).show()
                    atualizarTela()
                }
            }
            REQ_FUNDO -> pedirSemEconomiaBateria()
        }
    }

    private fun permissoesOk(req: Int) {
        if (req == REQ_MANUAL) {
            SpeedState.salvarManual(this, true)
        } else {
            SpeedState.salvarAuto(this, true)
            pedirLocalizacaoEmSegundoPlano()
        }
        sincronizarServico()
        atualizarTela()
    }

    /** Para ligar sozinho quando o celular liga, o Android exige "Permitir o tempo todo". */
    private fun pedirLocalizacaoEmSegundoPlano() {
        if (Build.VERSION.SDK_INT < 29 ||
            checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            pedirSemEconomiaBateria()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Localização o tempo todo")
            .setMessage(
                "Para o alerta ligar sozinho quando o celular for ligado, escolha " +
                    "\"Permitir o tempo todo\" na próxima tela."
            )
            .setPositiveButton("Continuar") { _, _ ->
                requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_FUNDO)
            }
            .setNegativeButton("Agora não") { _, _ -> pedirSemEconomiaBateria() }
            .show()
    }

    /** Evita que o Android feche o app em segundo plano para economizar bateria. */
    private fun pedirSemEconomiaBateria() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            // Alguns aparelhos não têm essa tela.
        }
    }

    private fun sincronizarServico() {
        val intent = Intent(this, SpeedService::class.java)
        if (SpeedState.manual(this) || SpeedState.auto(this)) {
            startForegroundService(intent)
        } else {
            stopService(intent)
        }
    }

    companion object {
        private const val REQ_MANUAL = 1
        private const val REQ_AUTO = 2
        private const val REQ_FUNDO = 3
    }
}
