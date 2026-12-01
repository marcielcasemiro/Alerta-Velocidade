package com.marciel.alertavelocidade

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Tela para cadastrar os trechos (início, fim e limite). */
class TrechosActivity : Activity() {

    private lateinit var lista: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val conteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        conteudo.addView(texto("Meus trechos", 26f, Color.WHITE, negrito = true))
        conteudo.addView(
            texto(
                "O alerta liga ao passar pelo INÍCIO (ex.: entrada do condomínio) e fica ligado, " +
                    "ande por onde andar, até passar pelo FIM (ex.: saída do condomínio). " +
                    "Para pegar uma coordenada: no Google Maps, toque e segure no ponto da rua " +
                    "e copie os números que aparecem (ex.: -23.550520, -46.633308).",
                15f, Color.parseColor("#FFB0B0B0")
            ).apply { setPadding(0, dp(8), 0, dp(12)) }
        )
        conteudo.addView(Button(this).apply {
            text = "+ Adicionar trecho"
            textSize = 18f
            setOnClickListener { abrirFormulario(null) }
        })
        lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        conteudo.addView(lista)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#FF121212"))
            addView(conteudo)
        })
    }

    override fun onResume() {
        super.onResume()
        mostrarLista()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun mostrarLista() {
        lista.removeAllViews()
        val trechos = TrechoStore.listar(this)
        if (trechos.isEmpty()) {
            lista.addView(texto("Nenhum trecho cadastrado ainda.", 16f, Color.parseColor("#FFB0B0B0")).apply {
                setPadding(0, dp(16), 0, 0)
            })
            return
        }
        trechos.forEach { t ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#FF1E1E1E"))
                setPadding(dp(14), dp(12), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }
            card.addView(texto("${t.nome}  ·  ${t.limite} km/h", 19f, Color.parseColor("#FFFFC107"), negrito = true))
            card.addView(
                texto(
                    "Início: ${TrechoStore.formatar(t.latIni, t.lonIni)}\nFim: ${TrechoStore.formatar(t.latFim, t.lonFim)}",
                    14f, Color.parseColor("#FFB0B0B0")
                )
            )
            val botoes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            botoes.addView(botaoPequeno("Editar") { abrirFormulario(t) })
            botoes.addView(botaoPequeno("Ver no mapa") { verNoMapa(t) })
            botoes.addView(botaoPequeno("Excluir") { confirmarExclusao(t) })
            card.addView(botoes)
            lista.addView(card)
        }
    }

    private fun verNoMapa(t: Trecho) {
        val url = String.format(
            Locale.US,
            "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f",
            t.latIni, t.lonIni, t.latFim, t.lonFim
        )
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "Nenhum app de mapa encontrado.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmarExclusao(t: Trecho) {
        AlertDialog.Builder(this)
            .setTitle("Excluir trecho")
            .setMessage("Excluir \"${t.nome}\"?")
            .setPositiveButton("Excluir") { _, _ ->
                TrechoStore.excluir(this, t.id)
                if (SpeedState.trechoAtivo?.id == t.id) SpeedState.trechoAtivo = null
                mostrarLista()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun abrirFormulario(existente: Trecho?) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val edtNome = EditText(this).apply {
            hint = "Nome (ex.: Av. Brasil)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(existente?.nome ?: "")
        }
        val edtInicio = EditText(this).apply {
            hint = "Início: -23.550520, -46.633308"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existente?.let { TrechoStore.formatar(it.latIni, it.lonIni) } ?: "")
        }
        val edtFim = EditText(this).apply {
            hint = "Fim: -23.560000, -46.640000"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(existente?.let { TrechoStore.formatar(it.latFim, it.lonFim) } ?: "")
        }
        val edtLimite = EditText(this).apply {
            hint = "Limite (km/h)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(existente?.limite?.toString() ?: SpeedState.limite(this@TrechosActivity).toString())
        }

        form.addView(rotulo("Nome"))
        form.addView(edtNome)
        form.addView(rotulo("INÍCIO – ex.: entrada (liga o alerta)"))
        form.addView(edtInicio)
        form.addView(Button(this).apply {
            text = "Usar minha posição atual"
            setOnClickListener { pegarPosicao(edtInicio) }
        })
        form.addView(rotulo("FIM – ex.: saída (desliga o alerta)"))
        form.addView(edtFim)
        form.addView(Button(this).apply {
            text = "Usar minha posição atual"
            setOnClickListener { pegarPosicao(edtFim) }
        })
        form.addView(rotulo("Velocidade limite (km/h)"))
        form.addView(edtLimite)

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existente == null) "Novo trecho" else "Editar trecho")
            .setView(ScrollView(this).apply { addView(form) })
            .setPositiveButton("Salvar", null)
            .setNegativeButton("Cancelar", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val ini = TrechoStore.lerCoordenada(edtInicio.text.toString())
                val fim = TrechoStore.lerCoordenada(edtFim.text.toString())
                val limite = edtLimite.text.toString().toIntOrNull()
                val erro = when {
                    ini == null -> "Coordenada de início inválida."
                    fim == null -> "Coordenada de fim inválida."
                    limite == null || limite !in 5..250 -> "Limite inválido."
                    else -> null
                }
                if (erro != null || ini == null || fim == null || limite == null) {
                    Toast.makeText(this, erro, Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val nome = edtNome.text.toString().trim().ifEmpty { "Trecho" }
                TrechoStore.salvar(
                    this,
                    Trecho(
                        existente?.id ?: System.currentTimeMillis(), nome,
                        ini.first, ini.second, fim.first, fim.second, limite
                    )
                )
                dialog.dismiss()
                mostrarLista()
            }
        }
        dialog.show()
    }

    /** Preenche o campo com a posição atual do GPS (espera uma leitura precisa por até 20 s). */
    private fun pegarPosicao(destino: EditText) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
            Toast.makeText(this, "Permita a localização e toque de novo.", Toast.LENGTH_LONG).show()
            return
        }

        val recente = SpeedState.ultimaLocalizacao
        if (recente != null && recente.accuracy <= PRECISAO_BOA &&
            SystemClock.elapsedRealtimeNanos() - recente.elapsedRealtimeNanos < 5_000_000_000L
        ) {
            destino.setText(TrechoStore.formatar(recente.latitude, recente.longitude))
            return
        }

        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "Ligue o GPS (Localização) do celular.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Pegando sua posição… aguarde alguns segundos.", Toast.LENGTH_SHORT).show()

        var melhor: Location? = null
        var terminou = false
        lateinit var ouvinte: LocationListener
        val terminar = {
            if (!terminou) {
                terminou = true
                lm.removeUpdates(ouvinte)
                val m = melhor
                if (m != null) {
                    destino.setText(TrechoStore.formatar(m.latitude, m.longitude))
                    Toast.makeText(this, "Posição salva (precisão ${m.accuracy.toInt()} m).", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Sem sinal de GPS. Tente em lugar aberto.", Toast.LENGTH_LONG).show()
                }
            }
        }
        ouvinte = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val atual = melhor
                if (atual == null || location.accuracy < atual.accuracy) melhor = location
                if (location.accuracy <= PRECISAO_BOA) terminar()
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, ouvinte, Looper.getMainLooper())
        } catch (e: SecurityException) {
            return
        }
        handler.postDelayed({ terminar() }, 20_000L)
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun texto(s: String, tamanho: Float, cor: Int, negrito: Boolean = false) = TextView(this).apply {
        text = s
        textSize = tamanho
        setTextColor(cor)
        if (negrito) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun rotulo(s: String) = TextView(this).apply {
        text = s
        textSize = 14f
        setPadding(0, dp(12), 0, 0)
    }

    private fun botaoPequeno(s: String, acao: () -> Unit) = Button(this).apply {
        text = s
        textSize = 13f
        setOnClickListener { acao() }
    }

    companion object {
        private const val PRECISAO_BOA = 15f
    }
}
