package br.com.threadsmart.acessibilidade

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import br.com.threadsmart.ContainerDoApp
import br.com.threadsmart.Notificador
import br.com.threadsmart.core.acessibilidade.AcaoPlanejada
import br.com.threadsmart.core.acessibilidade.ComparadorDeTela
import br.com.threadsmart.core.acessibilidade.DetectorDeSituacaoDaTela
import br.com.threadsmart.core.acessibilidade.DiagnosticoDeArvore
import br.com.threadsmart.core.acessibilidade.ExtratorDePublicacoes
import br.com.threadsmart.core.acessibilidade.GestoDeRolagem
import br.com.threadsmart.core.acessibilidade.PACOTE_THREADS
import br.com.threadsmart.core.acessibilidade.PlanejadorDeRolagem
import br.com.threadsmart.core.acessibilidade.PoliticaDeInteracao
import br.com.threadsmart.core.acessibilidade.PosCondicao
import br.com.threadsmart.core.acessibilidade.PublicacaoExtraida
import br.com.threadsmart.core.acessibilidade.ResultadoDaExtracao
import br.com.threadsmart.core.acessibilidade.RetanguloDeTela
import br.com.threadsmart.core.acessibilidade.SituacaoDaTela
import br.com.threadsmart.core.acessibilidade.VerificadorDePoscondicao
import br.com.threadsmart.core.config.ConfiguracoesApp
import br.com.threadsmart.core.navegacao.EstadoAssistente
import br.com.threadsmart.core.sessao.GerenciadorDeSessao
import br.com.threadsmart.core.sessao.ResultadoComando
import br.com.threadsmart.core.sessao.ResultadoConfirmacao
import br.com.threadsmart.core.sessao.ResultadoDaAnalise
import br.com.threadsmart.painel.PainelFlutuante
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Serviço de acessibilidade do ThreadSmart. Só lê a árvore da janela quando o aplicativo em primeiro plano
 * é o Threads e uma sessão está ativa. Por padrão apenas orienta o usuário; o toque no coração e a rolagem
 * pelo aplicativo são opcionais (configurações "toque assistido" e "navegação assistida").
 */
class ServicoDoThreadSmart : AccessibilityService(), PainelFlutuante.Acoes {

    private val handler = Handler(Looper.getMainLooper())
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var container: ContainerDoApp
    private lateinit var notificador: Notificador

    private var painel: PainelFlutuante? = null
    private var gerenciador: GerenciadorDeSessao? = null
    private var configuracoes = ConfiguracoesApp()

    private val extrator = ExtratorDePublicacoes()
    private val detectorDeSituacao = DetectorDeSituacaoDaTela()
    private val verificador = VerificadorDePoscondicao()

    private val analisadosNaSessao = HashSet<String>()
    private var publicacoesAnalisadas = 0
    private var idPendente: String? = null
    private var ultimosVisiveis: Set<String> = emptySet()
    private var idsAntesDaNavegacao: Set<String> = emptySet()
    private var navegacaoPedidaEm = 0L
    private var curtidaConfirmadaEm = 0L
    private var tocouPeloAplicativo = false

    private var analiseAgendada = false
    private var painelOculto = false
    var diagnosticoResumido: String = "Nenhuma leitura realizada."
        private set

    private val tarefaDeAnalise = Runnable {
        analiseAgendada = false
        if (!painelOculto && sessaoAtiva()) analisarTela()
    }
    private val tarefaDeVigia = object : Runnable {
        override fun run() {
            vigiarJanelaAtiva()
            if (sessaoAtiva()) handler.postDelayed(this, INTERVALO_DO_VIGIA_MS)
        }
    }
    private val receptorDeTela = object : BroadcastReceiver() {
        override fun onReceive(contexto: Context, intencao: Intent) {
            if (gerenciador?.usuarioSaiuDoThreads("Tela bloqueada") is ResultadoComando.Aceito) {
                limparPendencias()
                atualizarPainel("Tela bloqueada. Sessão pausada.")
            }
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
        container = ContainerDoApp.obter(this)
        notificador = Notificador(this)
        painelOculto = container.painelOculto || !container.consentimentoAceito
        painel = PainelFlutuante(this, this).also {
            if (!painelOculto) it.exibir()
            it.mostrarStatus(EstadoAssistente.IDLE, "Preparando...", 0)
        }
        registerReceiver(receptorDeTela, IntentFilter(Intent.ACTION_SCREEN_OFF))

        escopo.launch {
            try {
                configuracoes = container.repositorioDeConfiguracoes.configuracoes.first()
                aplicarConfiguracoes()
                val novo = withContext(Dispatchers.IO) { container.criarGerenciador(configuracoes) }
                if (container.restricaoPendente) novo.restaurarRestricaoPendente()
                gerenciador = novo
                atualizarPainel(
                    if (container.restricaoPendente) MENSAGEM_RESTRICAO else "Pronto. Abra o Threads e toque em Iniciar análise."
                )
                container.repositorioDeConfiguracoes.configuracoes.collect {
                    configuracoes = it
                    aplicarConfiguracoes()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                limparPendencias()
                if (sessaoAtiva() || gerenciador?.estado == EstadoAssistente.PAUSED) gerenciador?.encerrar()
                gerenciador = null
                atualizarPainel("Não foi possível preparar o serviço. Desative e reative a acessibilidade.")
            }
        }
    }

    override fun onInterrupt() {
        if (gerenciador?.usuarioSaiuDoThreads("Serviço interrompido pelo sistema") is ResultadoComando.Aceito) {
            limparPendencias()
            atualizarPainel("O sistema interrompeu o serviço. Sessão pausada.")
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        liberarRecursos()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        liberarRecursos()
        super.onDestroy()
    }

    private fun liberarRecursos() {
        if (sessaoAtiva() || gerenciador?.estado == EstadoAssistente.PAUSED) gerenciador?.encerrar()
        limparPendencias()
        runCatching { unregisterReceiver(receptorDeTela) }
        painel?.remover()
        painel = null
        escopo.cancel()
        if (instancia === this) instancia = null
    }

    private fun aplicarConfiguracoes() {
        painel?.aplicarTamanho(configuracoes.tamanhoDoPainel)
        painel?.vibracaoAtiva = configuracoes.vibracao
    }

    // ------------------------------------------------------------------ eventos e análise

    override fun onAccessibilityEvent(evento: AccessibilityEvent?) {
        if (evento?.packageName?.toString() != PACOTE_THREADS) return
        if (painelOculto || !sessaoAtiva()) return
        agendarAnalise()
    }

    private fun agendarAnalise() {
        // Não reinicia o temporizador a cada evento: feeds animados não podem impedir a leitura indefinidamente.
        if (painelOculto || !sessaoAtiva() || analiseAgendada) return
        val atraso = if (configuracoes.modoEconomico) {
            configuracoes.frequenciaDaAnaliseVisualMs * 2
        } else {
            configuracoes.frequenciaDaAnaliseVisualMs
        }
        analiseAgendada = handler.postDelayed(tarefaDeAnalise, atraso)
    }

    private fun sessaoAtiva(): Boolean = gerenciador?.estado in ESTADOS_ATIVOS

    private fun limparPendencias() {
        handler.removeCallbacksAndMessages(null)
        analiseAgendada = false
        idPendente = null
        idsAntesDaNavegacao = emptySet()
        ultimosVisiveis = emptySet()
        tocouPeloAplicativo = false
    }

    /** Só lê a janela se o aplicativo em primeiro plano for o Threads. Qualquer outro app nunca é lido. */
    private fun lerTela(): Conversao? {
        if (painelOculto || !container.consentimentoAceito || !sessaoAtiva()) return null
        val raizReal = rootInActiveWindow ?: return null
        if (raizReal.packageName?.toString() != PACOTE_THREADS) return null
        return try { ConversorDeArvore.converter(raizReal) } catch (_: RuntimeException) { null }
    }

    private fun telaAtual(): RetanguloDeTela {
        val metricas = resources.displayMetrics
        return RetanguloDeTela(0, 0, metricas.widthPixels, metricas.heightPixels)
    }

    private fun analisarTela() {
        val g = gerenciador ?: return
        if (g.estado !in ESTADOS_ATIVOS) return
        val conversao = lerTela() ?: run {
            diagnosticoResumido = "Janela do Threads indisponível para leitura."
            if (g.estado in ESTADOS_COM_PUBLICACAO || g.estado == EstadoAssistente.USER_CONFIRMED || g.estado == EstadoAssistente.NAVIGATION_REQUESTED) {
                g.usuarioSaiuDoThreads("Janela indisponível durante uma ação pendente")
                limparPendencias()
                atualizarPainel("Tela indisponível. Ação pendente cancelada; volte ao Threads e continue manualmente.")
            } else {
                atualizarPainel("Tela indisponível. Abra o Threads ou toque em Reanalisar.")
            }
            return
        }
        when (val extracao = extrator.extrair(conversao.raiz, telaAtual())) {
            ResultadoDaExtracao.ForaDoAlvo, ResultadoDaExtracao.TelaSensivel -> {
                g.usuarioSaiuDoThreads("Tela fora do alvo ou sensível")
                limparPendencias()
                diagnosticoResumido = "Leitura suspensa por segurança."
                atualizarPainel("Leitura suspensa. Volte ao feed e continue manualmente.")
            }
            is ResultadoDaExtracao.Extraida -> processar(g, conversao, extracao)
        }
    }

    private fun processar(g: GerenciadorDeSessao, conversao: Conversao, extracao: ResultadoDaExtracao.Extraida) {
        // 1) Avisos de restrição: interrompem tudo imediatamente.
        val restricao = g.analisarTextosDeAviso(extracao.textosForaDasPublicacoes)
        if (restricao.detectada) {
            container.restricaoPendente = true
            limparPendencias()
            notificador.alertar("ThreadSmart interrompeu a sessão", MENSAGEM_RESTRICAO)
            atualizarPainel(MENSAGEM_RESTRICAO)
            return
        }

        val quantidadeVisivel = extracao.publicacoes.count { it.fracaoVisivelDoBotao >= FRACAO_MINIMA }
        val situacao = detectorDeSituacao.analisar(conversao.raiz, extracao.textosForaDasPublicacoes, quantidadeVisivel > 0)
        diagnosticoResumido = "Tela: ${situacao.name} | Identificadas: ${extracao.publicacoes.size} | Visíveis: $quantidadeVisivel | Sem identificação: ${extracao.semIdentificacao}"
        // 2) Não preserva uma autorização antiga se a tela ficou indisponível.
        if (situacao != SituacaoDaTela.NORMAL && g.estado != EstadoAssistente.ANALYZING) {
            g.usuarioSaiuDoThreads("Tela temporariamente indisponível")
            limparPendencias()
            atualizarPainel("Tela indisponível. Sessão pausada e ação pendente cancelada.")
            return
        }
        // Carregamento global ou sem conexão: não analisa.
        when (situacao) {
            SituacaoDaTela.SEM_CONEXAO -> { atualizarPainel("Sem conexão com a internet. Aguardando."); return }
            SituacaoDaTela.CARREGANDO -> { atualizarPainel("Carregamento ou tela sem publicação reconhecível. Role manualmente ou reanalise."); return }
            SituacaoDaTela.NORMAL -> Unit
        }

        val visiveis = extracao.publicacoes.filter { it.fracaoVisivelDoBotao >= FRACAO_MINIMA }
            .map { it.observada.id }.toSet()
        ultimosVisiveis = visiveis

        // 3) Navegação pendente: conclui quando a tela mudou ou o tempo acabou.
        if (g.estado == EstadoAssistente.NAVIGATION_REQUESTED) {
            val progrediu = ComparadorDeTela.progrediu(idsAntesDaNavegacao, visiveis)
            val decorrido = SystemClock.elapsedRealtime() - navegacaoPedidaEm
            if (!progrediu && decorrido < TEMPO_MAXIMO_NAVEGACAO_MS) {
                agendarAnalise()
                return
            }
            val resultado = g.navegacaoConcluida(progrediu)
            if (resultado !is ResultadoComando.Aceito) {
                tratarComando(resultado)
                return
            }
        }

        // 4) Curtida confirmada, aguardando o usuário tocar (toque assistido desligado).
        if (g.estado == EstadoAssistente.USER_CONFIRMED && !tocouPeloAplicativo) {
            val id = idPendente
            if (id != null && verificador.verificar(extracao, id) == PosCondicao.CURTIDA_CONFIRMADA) {
                tratarComando(g.registrarResultadoDaCurtida(true))
                idPendente = null
                atualizarPainel("Curtida confirmada na tela.")
            } else if (SystemClock.elapsedRealtime() - curtidaConfirmadaEm > TEMPO_MAXIMO_CURTIDA_MS) {
                g.desistirDaCurtida()
                idPendente = null
                atualizarPainel("Tempo esgotado: nenhuma curtida foi confirmada pelo assistente.")
            } else {
                agendarAnalise()
            }
            return
        }

        // 5) A publicação pendente saiu da tela: segue em frente.
        val pendente = idPendente
        if (pendente != null && g.estado in ESTADOS_COM_PUBLICACAO && pendente !in visiveis) {
            g.ignorar()
            idPendente = null
        }

        // 6) Analisa a próxima publicação ainda não vista.
        if (g.estado == EstadoAssistente.ANALYZING) {
            val proxima = extracao.publicacoes.firstOrNull {
                it.fracaoVisivelDoBotao >= FRACAO_MINIMA && it.observada.id !in analisadosNaSessao
            }
            if (proxima == null) {
                atualizarPainel(when {
                    extracao.publicacoes.isEmpty() && extracao.semIdentificacao > 0 -> "Publicações sem identificação confiável. Use Diagnóstico da tela."
                    extracao.publicacoes.isEmpty() -> "Nenhum controle de publicação reconhecido. Use Diagnóstico da tela."
                    quantidadeVisivel == 0 -> "Nenhuma publicação totalmente visível. Role manualmente."
                    else -> "Nenhuma publicação nova visível. Role a tela."
                })
                return
            }
            val resultado = g.analisarPublicacao(proxima.observada)
            if (resultado !is ResultadoDaAnalise.Recusada && resultado !is ResultadoDaAnalise.PausaObrigatoria &&
                resultado !is ResultadoDaAnalise.Interrompida
            ) {
                analisadosNaSessao.add(proxima.observada.id)
                publicacoesAnalisadas++
            }
            idPendente = when (resultado) {
                is ResultadoDaAnalise.SugestaoDeCurtida -> resultado.idPublicacao
                is ResultadoDaAnalise.Informativa -> resultado.idPublicacao
                is ResultadoDaAnalise.JaCurtida -> resultado.idPublicacao
                is ResultadoDaAnalise.Indisponivel -> resultado.idPublicacao
                is ResultadoDaAnalise.Incerta -> resultado.idPublicacao
                else -> null
            }
            if (resultado is ResultadoDaAnalise.Interrompida) {
                notificador.alertar("ThreadSmart interrompeu a sessão", resultado.mensagem)
            }
            atualizarPainel(descrever(resultado))
            if (g.estado == EstadoAssistente.ANALYZING) agendarAnalise()
        }
    }

    /** Se o usuário sair do Threads (ou o sistema trocar a janela ativa), a sessão é pausada. */
    private fun vigiarJanelaAtiva() {
        val g = gerenciador ?: return
        if (g.estado !in ESTADOS_ATIVOS) return
        val pacote = rootInActiveWindow?.packageName?.toString() ?: return
        if (pacote != PACOTE_THREADS && g.usuarioSaiuDoThreads("Outro aplicativo em primeiro plano") is ResultadoComando.Aceito) {
            limparPendencias()
            atualizarPainel("Você saiu do Threads. Sessão pausada.")
        }
    }

    // ------------------------------------------------------------------ ações do painel

    /** Reabre apenas a interface; não autoriza nem inicia uma sessão. */
    fun reabrirPainel(): Boolean {
        if (!container.consentimentoAceito) return false
        if (!painelOculto && painel?.estaExibido == true) return true
        painelOculto = false
        container.painelOculto = false
        painel?.exibir()
        atualizarPainel(if (container.restricaoPendente) MENSAGEM_RESTRICAO else "Abra o Threads e inicie uma análise manualmente.")
        return painel?.estaExibido == true
    }

    override fun aoFechar() {
        painelOculto = true
        container.painelOculto = true
        limparPendencias()
        try {
            if (sessaoAtiva() || gerenciador?.estado == EstadoAssistente.PAUSED) gerenciador?.encerrar()
        } finally {
            painel?.remover()
        }
        diagnosticoResumido = "Painel fechado; nenhuma análise em execução."
    }

    override fun aoReanalisar() {
        if (!painelOculto && gerenciador?.estado == EstadoAssistente.ANALYZING) {
            atualizarPainel("Solicitação de leitura manual recebida.")
            agendarAnalise()
        }
    }

    override fun aoIniciar() {
        val g = gerenciador ?: return atualizarPainel("Aguarde: o serviço ainda está sendo preparado.")
        if (!container.consentimentoAceito) {
            return atualizarPainel("Abra o ThreadSmart e aceite o aviso de uso antes de começar.")
        }
        iniciarSessao(g, contaVerificada = false)
    }

    override fun aoReiniciarAposVerificacao() {
        val g = gerenciador ?: return
        iniciarSessao(g, contaVerificada = true)
    }

    private fun iniciarSessao(g: GerenciadorDeSessao, contaVerificada: Boolean) {
        if (painelOculto || !container.consentimentoAceito) return atualizarPainel("Aceite o aviso de uso antes de começar.")
        if (rootInActiveWindow?.packageName?.toString() != PACOTE_THREADS) return atualizarPainel("Abra o Threads antes de iniciar.")
        when (val r = g.iniciar(configuracoes.sessao, autorizadoPeloUsuario = true, contaVerificadaPeloUsuario = contaVerificada)) {
            ResultadoComando.Aceito -> {
                if (contaVerificada) container.restricaoPendente = false
                analisadosNaSessao.clear()
                publicacoesAnalisadas = 0
                idPendente = null
                ultimosVisiveis = emptySet()
                handler.removeCallbacks(tarefaDeVigia)
                handler.postDelayed(tarefaDeVigia, INTERVALO_DO_VIGIA_MS)
                atualizarPainel("Sessão iniciada. Abra o Threads e role o feed.")
                agendarAnalise()
            }
            else -> tratarComando(r)
        }
    }

    override fun aoPausar() {
        val r = gerenciador?.pausar()
        if (r is ResultadoComando.Aceito) limparPendencias()
        tratarComando(r)
    }

    override fun aoContinuar() {
        if (painelOculto || !container.consentimentoAceito) return atualizarPainel("Aceite o aviso de uso antes de continuar.")
        if (rootInActiveWindow?.packageName?.toString() != PACOTE_THREADS) return atualizarPainel("Volte ao Threads antes de continuar.")
        val r = gerenciador?.continuar()
        tratarComando(r)
        if (r is ResultadoComando.Aceito) {
            handler.removeCallbacks(tarefaDeVigia)
            handler.postDelayed(tarefaDeVigia, INTERVALO_DO_VIGIA_MS)
            agendarAnalise()
        }
    }

    override fun aoEncerrar() {
        if (container.restricaoPendente) {
            limparPendencias()
            return atualizarPainel(MENSAGEM_RESTRICAO)
        }
        tratarComando(gerenciador?.encerrar())
        limparPendencias()
    }

    override fun aoAcionarEmergencia() {
        tratarComando(gerenciador?.acionarEmergencia())
        limparPendencias()
    }

    override fun aoIgnorar() {
        tratarComando(gerenciador?.ignorar())
        idPendente = null
        agendarAnalise()
    }

    override fun aoCurtir() {
        if (painelOculto || !container.consentimentoAceito) return
        val g = gerenciador ?: return
        when (g.estado) {
            EstadoAssistente.POST_DETECTED -> {
                val r = g.solicitarRevisaoDeCurtida()
                if (r is ResultadoComando.Aceito) atualizarPainel("Toque em Confirmar curtida se quiser curtir esta publicação.")
                else tratarComando(r)
            }
            EstadoAssistente.AWAITING_CONFIRMATION -> confirmarCurtida(g)
            else -> atualizarPainel("Não há publicação aguardando decisão.")
        }
    }

    private fun confirmarCurtida(g: GerenciadorDeSessao) {
        val id = idPendente ?: return
        val conversao = lerTela() ?: return atualizarPainel("O Threads não está na tela.")
        val extracao = extrator.extrair(conversao.raiz, telaAtual()) as? ResultadoDaExtracao.Extraida
            ?: return atualizarPainel("Não foi possível ler a tela agora.")
        val restricao = g.analisarTextosDeAviso(extracao.textosForaDasPublicacoes)
        if (restricao.detectada) {
            container.restricaoPendente = true
            limparPendencias()
            notificador.alertar("ThreadSmart interrompeu a sessão", MENSAGEM_RESTRICAO)
            return atualizarPainel(MENSAGEM_RESTRICAO)
        }
        val haVisivel = extracao.publicacoes.any { it.fracaoVisivelDoBotao >= FRACAO_MINIMA }
        if (detectorDeSituacao.analisar(conversao.raiz, extracao.textosForaDasPublicacoes, haVisivel) != SituacaoDaTela.NORMAL) {
            g.ignorar()
            idPendente = null
            return atualizarPainel("Tela em carregamento ou sem conexão. Confirmação cancelada.")
        }
        val publicacao = extracao.publicacoes.firstOrNull { it.observada.id == id && it.fracaoVisivelDoBotao >= FRACAO_MINIMA }
        if (publicacao == null) {
            g.ignorar()
            idPendente = null
            return atualizarPainel("A publicação saiu da tela; nada foi curtido.")
        }
        when (val r = g.confirmarCurtida(id, publicacao.observada.evidenciasCurtida)) {
            is ResultadoConfirmacao.LiberarCurtida -> executarCurtida(g, conversao, publicacao)
            is ResultadoConfirmacao.Recusada -> atualizarPainel(r.motivo)
            is ResultadoConfirmacao.PausaObrigatoria -> atualizarPainel("Pausa obrigatória de ${r.restanteMs / 1000}s.")
            is ResultadoConfirmacao.Interrompida -> {
                notificador.alertar("ThreadSmart interrompeu a sessão", r.mensagem)
                atualizarPainel("Sessão interrompida: ${r.mensagem}")
            }
        }
    }

    private fun executarCurtida(g: GerenciadorDeSessao, conversao: Conversao, publicacao: PublicacaoExtraida) {
        curtidaConfirmadaEm = SystemClock.elapsedRealtime()
        val id = publicacao.observada.id
        if (PoliticaDeInteracao.paraCurtida(configuracoes.toqueAssistido) == AcaoPlanejada.TOCAR_NO_BOTAO) {
            tocouPeloAplicativo = true
            val noReal = conversao.originais[publicacao.botaoCurtir]
            val tocou = noReal?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            handler.postDelayed({ conferirCurtida(g, id, tocou) }, ATRASO_DA_CONFERENCIA_MS)
        } else {
            tocouPeloAplicativo = false
            atualizarPainel("Confirmado. Toque você mesmo no coração da publicação.")
            agendarAnalise()
        }
    }

    /** Confere na tela se a curtida realmente aconteceu, em vez de confiar no comando enviado. */
    private fun conferirCurtida(g: GerenciadorDeSessao, id: String, tocou: Boolean) {
        if (painelOculto || g !== gerenciador || g.estado != EstadoAssistente.USER_CONFIRMED || id != idPendente) return
        val conversao = lerTela()
        val extracao = conversao?.let { extrator.extrair(it.raiz, telaAtual()) }
        val confirmada = tocou && extracao != null && verificador.verificar(extracao, id) == PosCondicao.CURTIDA_CONFIRMADA
        tratarComando(g.registrarResultadoDaCurtida(confirmada))
        idPendente = null
        tocouPeloAplicativo = false
        atualizarPainel(if (confirmada) "Curtida confirmada na tela." else "A curtida não foi confirmada na tela.")
        agendarAnalise()
    }

    override fun aoPedirProxima() = navegar(paraBaixo = false)

    override fun aoAtualizarFeed() = navegar(paraBaixo = true)

    private fun navegar(paraBaixo: Boolean) {
        if (painelOculto || !container.consentimentoAceito) return
        if (rootInActiveWindow?.packageName?.toString() != PACOTE_THREADS) return atualizarPainel("Volte ao Threads antes de navegar.")
        val g = gerenciador ?: return
        val r = g.solicitarNavegacao()
        if (r !is ResultadoComando.Aceito) return tratarComando(r)
        idsAntesDaNavegacao = ultimosVisiveis
        navegacaoPedidaEm = SystemClock.elapsedRealtime()
        idPendente = null
        if (PoliticaDeInteracao.paraRolagem(configuracoes.navegacaoAssistida) == AcaoPlanejada.TOCAR_NO_BOTAO) {
            val tela = telaAtual()
            rolar(
                if (paraBaixo) PlanejadorDeRolagem.paraPublicacaoAnterior(tela, 0.6)
                else PlanejadorDeRolagem.paraProximaPublicacao(tela)
            )
            atualizarPainel(if (paraBaixo) "Atualizando o feed..." else "Rolando para a próxima publicação...")
        } else {
            atualizarPainel(if (paraBaixo) "Puxe o feed para atualizar." else "Role a tela até a próxima publicação.")
        }
        agendarAnalise()
    }

    private fun rolar(gesto: GestoDeRolagem) {
        val caminho = Path().apply {
            moveTo(gesto.x0.toFloat(), gesto.y0.toFloat())
            lineTo(gesto.x1.toFloat(), gesto.y1.toFloat())
        }
        val descricao = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(caminho, 0, gesto.duracaoMs))
            .build()
        dispatchGesture(descricao, null, null)
    }

    /** Copia para a área de transferência a estrutura da tela do Threads (textos longos são omitidos). */
    override fun aoCapturarDiagnostico() {
        if (!container.consentimentoAceito || !sessaoAtiva()) return atualizarPainel("Inicie uma sessão com consentimento para gerar o diagnóstico.")
        val conversao = lerTela() ?: return atualizarPainel("Abra o Threads e tente de novo: ele precisa estar na tela.")
        if (extrator.extrair(conversao.raiz, telaAtual()) !is ResultadoDaExtracao.Extraida) return atualizarPainel("Diagnóstico indisponível nesta tela.")
        val relatorio = "$diagnosticoResumido\n\n" + DiagnosticoDeArvore.formatar(conversao.raiz, redigirTextos = true)
        val area = getSystemService(ClipboardManager::class.java)
        area?.setPrimaryClip(ClipData.newPlainText("Diagnóstico do ThreadSmart", relatorio))
        atualizarPainel("Diagnóstico copiado (${relatorio.length} caracteres). Cole onde quiser analisar.")
    }

    /** Revoga o acesso imediatamente, antes da limpeza do histórico. */
    fun revogarConsentimento() {
        painelOculto = true
        limparPendencias()
        if (sessaoAtiva() || gerenciador?.estado == EstadoAssistente.PAUSED) gerenciador?.encerrar()
        painel?.remover()
        disableSelf()
    }

    // ------------------------------------------------------------------ apresentação

    private fun tratarComando(resultado: ResultadoComando?) {
        when (resultado) {
            null, ResultadoComando.Aceito -> atualizarPainel(null)
            is ResultadoComando.Recusado -> atualizarPainel(resultado.motivo)
            is ResultadoComando.PausaObrigatoria -> atualizarPainel("Pausa obrigatória: faltam ${resultado.restanteMs / 1000}s.")
            is ResultadoComando.Interrompido -> {
                notificador.alertar("ThreadSmart interrompeu a sessão", resultado.mensagem)
                atualizarPainel("Sessão interrompida: ${resultado.mensagem}")
            }
        }
    }

    private fun atualizarPainel(mensagem: String?) {
        val estado = gerenciador?.estado ?: EstadoAssistente.IDLE
        val aviso = gerenciador?.avisoAtual
        val texto = listOfNotNull(mensagem, aviso).joinToString("\n")
        painel?.mostrarStatus(estado, texto, publicacoesAnalisadas)
    }

    private fun descrever(r: ResultadoDaAnalise): String = when (r) {
        is ResultadoDaAnalise.SugestaoDeCurtida ->
            "Sugestão: curtir? Relevância ${r.relevancia}, confiança ${r.confianca}."
        is ResultadoDaAnalise.Informativa -> "${r.motivo} (relevância ${r.relevancia})"
        is ResultadoDaAnalise.JaCurtida -> "Esta publicação já está curtida."
        is ResultadoDaAnalise.Indisponivel -> "O botão de curtir está indisponível."
        is ResultadoDaAnalise.Incerta -> "Estado incerto: ${r.motivo}"
        is ResultadoDaAnalise.Ignorada -> "Publicação ignorada (${r.motivo.name.lowercase()})."
        is ResultadoDaAnalise.PausaObrigatoria -> "Pausa obrigatória de ${r.restanteMs / 1000}s."
        is ResultadoDaAnalise.Interrompida -> "Sessão interrompida: ${r.mensagem}"
        is ResultadoDaAnalise.Recusada -> r.motivo
    }

    companion object {
        @Volatile
        var instancia: ServicoDoThreadSmart? = null
            private set

        private const val FRACAO_MINIMA = 0.9
        private const val INTERVALO_DO_VIGIA_MS = 1_500L
        private const val TEMPO_MAXIMO_NAVEGACAO_MS = 2_500L
        private const val TEMPO_MAXIMO_CURTIDA_MS = 20_000L
        private const val ATRASO_DA_CONFERENCIA_MS = 800L

        private const val MENSAGEM_RESTRICAO =
            "Foi detectado um aviso de restrição. Todas as operações foram interrompidas. Verifique a situação da " +
                "conta pelos canais oficiais (aplicativo e Central de Ajuda do Instagram/Threads) antes de reiniciar."

        private val ESTADOS_ATIVOS = setOf(
            EstadoAssistente.ANALYZING, EstadoAssistente.POST_DETECTED, EstadoAssistente.ALREADY_LIKED,
            EstadoAssistente.AWAITING_CONFIRMATION, EstadoAssistente.USER_CONFIRMED,
            EstadoAssistente.NAVIGATION_REQUESTED, EstadoAssistente.LOADING
        )
        private val ESTADOS_COM_PUBLICACAO = setOf(
            EstadoAssistente.POST_DETECTED, EstadoAssistente.ALREADY_LIKED, EstadoAssistente.AWAITING_CONFIRMATION
        )
    }
}
