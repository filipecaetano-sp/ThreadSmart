package br.com.threadsmart.painel

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import br.com.threadsmart.core.config.TamanhoDoPainel
import br.com.threadsmart.core.navegacao.EstadoAssistente

/**
 * Painel flutuante simples, feito com Views (sem Compose) para consumir pouca memória. Usa a janela de
 * sobreposição do próprio serviço de acessibilidade, que não exige a permissão "sobrepor a outros apps".
 * Pode ser arrastado pelo cabeçalho, minimizado para uma bolha e ter o tamanho alternado.
 */
class PainelFlutuante(
    private val servico: AccessibilityService,
    private val acoes: Acoes
) {
    interface Acoes {
        fun aoFechar()
        fun aoReanalisar()
        fun aoIniciar()
        fun aoReiniciarAposVerificacao()
        fun aoPausar()
        fun aoContinuar()
        fun aoEncerrar()
        fun aoAcionarEmergencia()
        fun aoCurtir()
        fun aoIgnorar()
        fun aoPedirProxima()
        fun aoAtualizarFeed()
        fun aoCapturarDiagnostico()
    }

    var vibracaoAtiva: Boolean = true
    private var tamanho = TamanhoDoPainel.MEDIO
    private var minimizado = false
    private var anexado = false
    val estaExibido: Boolean get() = anexado

    private val janelas: WindowManager = servico.getSystemService(WindowManager::class.java)
    private val densidade = servico.resources.displayMetrics.density

    private val parametros = WindowManager.LayoutParams(
        0,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = dp(8)
        y = dp(120)
    }

    private val indicador = TextView(servico).apply { text = "●"; textSize = 16f; setTextColor(COR_INATIVO) }
    private val titulo = TextView(servico).apply {
        text = " ThreadSmart"; textSize = 14f; setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    private val botaoTamanho = botaoPequeno("⤢") { alternarTamanho() }
    private val botaoMinimizar = botaoPequeno("—") { alternarMinimizacao() }.apply { contentDescription = "Minimizar painel" }
    private val botaoFechar = botaoPequeno("×") { acoes.aoFechar() }.apply { contentDescription = "Fechar painel e encerrar sessão" }
    private val estadoView = TextView(servico).apply { textSize = 13f; setTextColor(COR_DESTAQUE) }
    private val mensagemView = TextView(servico).apply { textSize = 12f; setTextColor(Color.LTGRAY) }
    private val contadorView = TextView(servico).apply { textSize = 11f; setTextColor(Color.GRAY) }

    private val iniciar = botao("Iniciar análise") { acoes.aoIniciar() }
    private val reiniciar = botao("Conta verificada: reiniciar") { acoes.aoReiniciarAposVerificacao() }
    private val pausar = botao("Pausar") { acoes.aoPausar() }
    private val continuar = botao("Continuar") { acoes.aoContinuar() }
    private val curtir = botao("Revisar curtida") { acoes.aoCurtir() }
    private val ignorar = botao("Ignorar") { acoes.aoIgnorar() }
    private val proxima = botao("Próxima") { acoes.aoPedirProxima() }
    private val atualizar = botao("Atualizar feed") { acoes.aoAtualizarFeed() }
    private val encerrar = botao("Encerrar") { acoes.aoEncerrar() }
    private val emergencia = botao("EMERGÊNCIA") { acoes.aoAcionarEmergencia() }.apply { setBackgroundColor(COR_ALERTA) }
    private val diagnostico = botao("Diagnóstico da tela") { acoes.aoCapturarDiagnostico() }
    private val reanalisar = botao("Reanalisar tela") { acoes.aoReanalisar() }

    private val corpo = LinearLayout(servico).apply {
        orientation = LinearLayout.VERTICAL
        addView(estadoView)
        addView(mensagemView)
        addView(contadorView)
        listOf(iniciar, reiniciar, continuar, pausar, curtir, ignorar, proxima, atualizar, reanalisar, diagnostico, encerrar)
            .forEach { addView(it) }
    }

    private val rolagem = object : ScrollView(servico) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val limite = (resources.displayMetrics.heightPixels * 0.52f).toInt().coerceAtLeast(dp(120))
            val modo = View.MeasureSpec.getMode(heightMeasureSpec)
            val tamanho = View.MeasureSpec.getSize(heightMeasureSpec)
            val maximo = if (modo == View.MeasureSpec.UNSPECIFIED) limite else minOf(tamanho, limite)
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maximo, View.MeasureSpec.AT_MOST))
        }
    }.apply { isFillViewport = false; addView(corpo) }

    private val cabecalho = LinearLayout(servico).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(indicador)
        addView(titulo)
        addView(botaoTamanho)
        addView(botaoMinimizar)
        addView(botaoFechar)
    }

    private val raiz = LinearLayout(servico).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = GradientDrawable().apply {
            setColor(COR_FUNDO)
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), COR_DESTAQUE)
        }
        addView(cabecalho)
        addView(rolagem)
        addView(emergencia)
    }

    init {
        aplicarTamanho(tamanho)
        habilitarArraste()
    }

    fun exibir() {
        if (anexado) return
        try {
            janelas.addView(raiz, parametros)
            anexado = true
        } catch (_: RuntimeException) {
            anexado = false
        }
    }

    fun remover() {
        if (!anexado) return
        try {
            janelas.removeView(raiz)
        } catch (_: RuntimeException) {
            // A janela já havia sido removida pelo sistema.
        }
        anexado = false
    }

    fun aplicarTamanho(novo: TamanhoDoPainel) {
        tamanho = novo
        val largura = when (novo) {
            TamanhoDoPainel.PEQUENO -> 200
            TamanhoDoPainel.MEDIO -> 260
            TamanhoDoPainel.GRANDE -> 320
        }
        parametros.width = if (minimizado) WindowManager.LayoutParams.WRAP_CONTENT else minOf(dp(largura), (servico.resources.displayMetrics.widthPixels - dp(16)).coerceAtLeast(dp(100)))
        atualizarJanela()
    }

    fun mostrarStatus(estado: EstadoAssistente, mensagem: String, publicacoesAnalisadas: Int) {
        estadoView.text = descricaoDoEstado(estado)
        mensagemView.text = mensagem
        contadorView.text = "Publicações analisadas: $publicacoesAnalisadas"
        indicador.setTextColor(corDoEstado(estado))
        estadoView.setTextColor(corDoEstado(estado))

        val ativos = estado in ESTADOS_ATIVOS
        mostrar(iniciar, estado == EstadoAssistente.IDLE || estado == EstadoAssistente.STOPPED || estado == EstadoAssistente.ERROR)
        mostrar(reiniciar, estado == EstadoAssistente.RESTRICTION_DETECTED)
        mostrar(pausar, ativos)
        mostrar(continuar, estado == EstadoAssistente.PAUSED)
        mostrar(curtir, estado == EstadoAssistente.POST_DETECTED || estado == EstadoAssistente.AWAITING_CONFIRMATION)
        curtir.text = if (estado == EstadoAssistente.AWAITING_CONFIRMATION) "Confirmar curtida" else "Revisar curtida"
        mostrar(
            ignorar,
            estado == EstadoAssistente.POST_DETECTED || estado == EstadoAssistente.ALREADY_LIKED ||
                estado == EstadoAssistente.AWAITING_CONFIRMATION
        )
        val podeNavegar = estado == EstadoAssistente.ANALYZING || estado == EstadoAssistente.POST_DETECTED ||
            estado == EstadoAssistente.ALREADY_LIKED
        mostrar(proxima, podeNavegar)
        mostrar(atualizar, podeNavegar)
        mostrar(diagnostico, ativos)
        mostrar(reanalisar, estado == EstadoAssistente.ANALYZING)
        mostrar(encerrar, estado != EstadoAssistente.IDLE && estado != EstadoAssistente.STOPPED && estado != EstadoAssistente.RESTRICTION_DETECTED)
        mostrar(emergencia, ativos || estado == EstadoAssistente.PAUSED)
    }

    private fun mostrar(botao: Button, visivel: Boolean) {
        botao.visibility = if (visivel) View.VISIBLE else View.GONE
    }

    private fun alternarMinimizacao() {
        minimizado = !minimizado
        rolagem.visibility = if (minimizado) View.GONE else View.VISIBLE
        // Emergência fica fora da rolagem e permanece disponível em sessão ativa.
        titulo.visibility = if (minimizado) View.GONE else View.VISIBLE
        botaoTamanho.visibility = if (minimizado) View.GONE else View.VISIBLE
        botaoMinimizar.text = if (minimizado) "▢" else "—"
        botaoMinimizar.contentDescription = if (minimizado) "Expandir painel" else "Minimizar painel"
        aplicarTamanho(tamanho)
    }

    private fun alternarTamanho() {
        val proximo = when (tamanho) {
            TamanhoDoPainel.PEQUENO -> TamanhoDoPainel.MEDIO
            TamanhoDoPainel.MEDIO -> TamanhoDoPainel.GRANDE
            TamanhoDoPainel.GRANDE -> TamanhoDoPainel.PEQUENO
        }
        aplicarTamanho(proximo)
    }

    private fun atualizarJanela() {
        if (!anexado) return
        try {
            janelas.updateViewLayout(raiz, parametros)
        } catch (_: RuntimeException) {
            anexado = false
        }
    }

    private fun habilitarArraste() {
        var inicioX = 0
        var inicioY = 0
        var toqueX = 0f
        var toqueY = 0f
        cabecalho.setOnTouchListener { _, evento ->
            when (evento.action) {
                MotionEvent.ACTION_DOWN -> {
                    inicioX = parametros.x
                    inicioY = parametros.y
                    toqueX = evento.rawX
                    toqueY = evento.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val tela = servico.resources.displayMetrics
                    parametros.x = (inicioX + (evento.rawX - toqueX).toInt()).coerceIn(0, (tela.widthPixels - raiz.width).coerceAtLeast(0))
                    parametros.y = (inicioY + (evento.rawY - toqueY).toInt()).coerceIn(0, (tela.heightPixels - raiz.height - dp(48)).coerceAtLeast(0))
                    atualizarJanela()
                    true
                }
                else -> false
            }
        }
    }

    private fun botao(rotulo: String, aoClicar: () -> Unit) = Button(servico).apply {
        text = rotulo
        textSize = 13f
        minHeight = dp(40)
        minimumHeight = dp(40)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(COR_BOTAO); cornerRadius = dp(8).toFloat() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
        setOnClickListener {
            if (vibracaoAtiva) it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            aoClicar()
        }
    }

    private fun botaoPequeno(rotulo: String, aoClicar: () -> Unit) = Button(servico).apply {
        text = rotulo
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.TRANSPARENT)
        minWidth = 0
        minimumWidth = 0
        setPadding(0, 0, 0, 0)
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(44))
        setOnClickListener { aoClicar() }
    }

    private fun dp(valor: Int): Int = (valor * densidade).toInt()

    private fun descricaoDoEstado(estado: EstadoAssistente): String = when (estado) {
        EstadoAssistente.IDLE -> "Pronto"
        EstadoAssistente.ANALYZING -> "Analisando"
        EstadoAssistente.POST_DETECTED -> "Publicação detectada"
        EstadoAssistente.ALREADY_LIKED -> "Já curtida"
        EstadoAssistente.AWAITING_CONFIRMATION -> "Aguardando a sua confirmação"
        EstadoAssistente.USER_CONFIRMED -> "Confirmado"
        EstadoAssistente.NAVIGATION_REQUESTED -> "Navegando"
        EstadoAssistente.LOADING -> "Carregando"
        EstadoAssistente.PAUSED -> "Pausado"
        EstadoAssistente.RESTRICTION_DETECTED -> "Restrição detectada"
        EstadoAssistente.ERROR -> "Interrompido por erro"
        EstadoAssistente.STOPPED -> "Encerrado"
    }

    private fun corDoEstado(estado: EstadoAssistente): Int = when (estado) {
        EstadoAssistente.RESTRICTION_DETECTED, EstadoAssistente.ERROR -> COR_ALERTA
        EstadoAssistente.PAUSED, EstadoAssistente.LOADING -> COR_AVISO
        EstadoAssistente.IDLE, EstadoAssistente.STOPPED -> COR_INATIVO
        else -> COR_ATIVO
    }

    private companion object {
        val COR_FUNDO = Color.argb(235, 0, 0, 0)
        val COR_BOTAO = Color.rgb(38, 38, 38)
        val COR_DESTAQUE = Color.rgb(187, 160, 255)
        val COR_ALERTA = Color.rgb(160, 20, 20)
        val COR_AVISO = Color.rgb(255, 167, 38)
        val COR_ATIVO = Color.rgb(102, 187, 106)
        val COR_INATIVO = Color.GRAY
        val ESTADOS_ATIVOS = setOf(
            EstadoAssistente.ANALYZING, EstadoAssistente.POST_DETECTED, EstadoAssistente.ALREADY_LIKED,
            EstadoAssistente.AWAITING_CONFIRMATION, EstadoAssistente.USER_CONFIRMED,
            EstadoAssistente.NAVIGATION_REQUESTED, EstadoAssistente.LOADING
        )
    }
}
