package br.com.threadsmart.core

import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RepositorioEmMemoria
import br.com.threadsmart.core.armazenamento.TipoEvento
import br.com.threadsmart.core.config.ConfiguracaoGuardian
import br.com.threadsmart.core.config.ConfiguracaoSessao
import br.com.threadsmart.core.config.ModoDeFuncionamento
import br.com.threadsmart.core.inteligencia.CategoriaInteresse
import br.com.threadsmart.core.inteligencia.ClassificadorRelevancia
import br.com.threadsmart.core.inteligencia.MotivoBloqueioConteudo
import br.com.threadsmart.core.inteligencia.PerfilInteresses
import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.modelo.FonteEvidencia
import br.com.threadsmart.core.navegacao.EstadoAssistente
import br.com.threadsmart.core.navegacao.MaquinaDeEstados
import br.com.threadsmart.core.protecao.AccountGuardian
import br.com.threadsmart.core.protecao.DetectorRestricoes
import br.com.threadsmart.core.protecao.MotivoBloqueio
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import br.com.threadsmart.core.sessao.GerenciadorDeSessao
import br.com.threadsmart.core.sessao.PublicacaoObservada
import br.com.threadsmart.core.sessao.ResultadoComando
import br.com.threadsmart.core.sessao.ResultadoConfirmacao
import br.com.threadsmart.core.sessao.ResultadoDaAnalise
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class GerenciadorDeSessaoTest {

    private class Cenario(
        configGuardian: ConfiguracaoGuardian = ConfiguracaoGuardian(duracaoPausaMs = 0),
        perfil: PerfilInteresses = PerfilInteresses(categorias = listOf(CategoriaInteresse("Academia", setOf("treino")))),
        origem: OrigemDados = OrigemDados.REAL
    ) {
        val relogio = RelogioFalso(agora = 1_000_000L)
        val repositorio = RepositorioEmMemoria()
        val guardian = AccountGuardian(configGuardian, relogio)
        val maquina = MaquinaDeEstados()
        val gerenciador = GerenciadorDeSessao(
            guardian, maquina, ClassificadorCurtida(), ClassificadorRelevancia(perfil),
            DetectorRestricoes(), repositorio, relogio, origem, geradorDeId = { "sessao-1" }
        )

        fun tipos() = repositorio.listar(0, Long.MAX_VALUE).map { it.tipo }
        fun contar(tipo: TipoEvento) = tipos().count { it == tipo }

        fun iniciar(modo: ModoDeFuncionamento = ModoDeFuncionamento.REVISAO_RAPIDA, relevanciaMinima: Int = 40) {
            val r = gerenciador.iniciar(ConfiguracaoSessao(modo, relevanciaMinima), autorizadoPeloUsuario = true)
            assertEquals(ResultadoComando.Aceito, r)
        }
    }

    private val naoCurtida = listOf(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, Confianca.de(95)))
    private val jaCurtida = listOf(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.JA_CURTIDA, Confianca.de(95)))
    private val incerta = listOf(EvidenciaCurtida(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, Confianca.de(100)))

    private fun post(
        id: String,
        evidencias: List<EvidenciaCurtida> = naoCurtida,
        texto: String = "texto exclusivo $id alpha$id bravo$id charlie$id delta$id echo$id foxtrot$id"
    ) = PublicacaoObservada(id, texto, evidencias)

    @Test
    fun iniciarExigeAutorizacaoDoUsuario() {
        val c = Cenario()
        val r = c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = false)
        assertTrue(r is ResultadoComando.Recusado)
        assertEquals(EstadoAssistente.IDLE, c.gerenciador.estado)
    }

    @Test
    fun naoPermiteIniciarDuasSessoesAoMesmoTempo() {
        val c = Cenario()
        c.iniciar()
        assertTrue(c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true) is ResultadoComando.Recusado)
    }

    @Test
    fun fluxoCompletoDeCurtidaConfirmadaPeloUsuario() {
        val c = Cenario()
        c.iniciar()
        val analise = c.gerenciador.analisarPublicacao(post("p1"))
        assertTrue(analise is ResultadoDaAnalise.SugestaoDeCurtida)
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
        val confirmacao = c.gerenciador.confirmarCurtida("p1", naoCurtida)
        assertEquals(ResultadoConfirmacao.LiberarCurtida("p1"), confirmacao)
        assertEquals(EstadoAssistente.USER_CONFIRMED, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.registrarResultadoDaCurtida(sucesso = true))
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
        assertEquals(1, c.contar(TipoEvento.PUBLICACAO_ANALISADA))
        assertEquals(1, c.contar(TipoEvento.SESSAO_INICIADA))
    }

    @Test
    fun reverificacaoImpedeDescurtirPublicacaoQueMudou() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        val r = c.gerenciador.confirmarCurtida("p1", jaCurtida)
        assertTrue(r is ResultadoConfirmacao.Recusada)
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
        assertEquals(0, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
        assertEquals(1, c.contar(TipoEvento.ERRO_DE_RECONHECIMENTO))
    }

    @Test
    fun reverificacaoIncertaCancelaACurtida() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        assertTrue(c.gerenciador.confirmarCurtida("p1", incerta) is ResultadoConfirmacao.Recusada)
        assertEquals(0, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
    }

    @Test
    fun confirmarOutraPublicacaoOuSemPedidoEhRecusado() {
        val c = Cenario()
        c.iniciar()
        assertTrue(c.gerenciador.confirmarCurtida("p1", naoCurtida) is ResultadoConfirmacao.Recusada)
        c.gerenciador.analisarPublicacao(post("p1"))
        assertTrue(c.gerenciador.confirmarCurtida("outra", naoCurtida) is ResultadoConfirmacao.Recusada)
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
    }

    @Test
    fun modoObservadorNuncaPedeConfirmacaoNemNavega() {
        val c = Cenario()
        c.iniciar(ModoDeFuncionamento.OBSERVADOR)
        assertTrue(c.gerenciador.analisarPublicacao(post("p1")) is ResultadoDaAnalise.Informativa)
        assertEquals(EstadoAssistente.POST_DETECTED, c.gerenciador.estado)
        assertTrue(c.gerenciador.solicitarRevisaoDeCurtida() is ResultadoComando.Recusado)
        assertTrue(c.gerenciador.solicitarNavegacao() is ResultadoComando.Recusado)
        assertEquals(0, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
    }

    @Test
    fun modoInteligenteSoSugereQuandoARelevanciaBasta() {
        val c = Cenario()
        c.iniciar(ModoDeFuncionamento.INTELIGENTE, relevanciaMinima = 20)
        val baixa = c.gerenciador.analisarPublicacao(post("p1", texto = "receita de bolo de cenoura com cobertura"))
        assertTrue(baixa is ResultadoDaAnalise.Informativa)
        c.gerenciador.ignorar()
        val alta = c.gerenciador.analisarPublicacao(post("p2", texto = "meu treino de hoje foi muito bom"))
        assertTrue(alta is ResultadoDaAnalise.SugestaoDeCurtida)
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
    }

    @Test
    fun usuarioPodePedirRevisaoDeUmaPublicacaoNaoSugerida() {
        val c = Cenario()
        c.iniciar(ModoDeFuncionamento.INTELIGENTE, relevanciaMinima = 90)
        c.gerenciador.analisarPublicacao(post("p1", texto = "meu treino de hoje foi muito bom"))
        assertEquals(EstadoAssistente.POST_DETECTED, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.solicitarRevisaoDeCurtida())
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
    }

    @Test
    fun publicacaoJaCurtidaNuncaGeraSugestaoNemRevisao() {
        val c = Cenario()
        c.iniciar()
        val r = c.gerenciador.analisarPublicacao(post("p1", jaCurtida))
        assertTrue(r is ResultadoDaAnalise.JaCurtida)
        assertEquals(EstadoAssistente.ALREADY_LIKED, c.gerenciador.estado)
        assertTrue(c.gerenciador.solicitarRevisaoDeCurtida() is ResultadoComando.Recusado)
        assertEquals(1, c.contar(TipoEvento.JA_CURTIDA))
    }

    @Test
    fun publicacaoIncertaNaoPodeSerRevisadaParaCurtir() {
        val c = Cenario()
        c.iniciar()
        assertTrue(c.gerenciador.analisarPublicacao(post("p1", incerta)) is ResultadoDaAnalise.Incerta)
        assertTrue(c.gerenciador.solicitarRevisaoDeCurtida() is ResultadoComando.Recusado)
        assertEquals(1, c.contar(TipoEvento.ERRO_DE_RECONHECIMENTO))
    }

    @Test
    fun falhasDeReconhecimentoConsecutivasInterrompemASessao() {
        val c = Cenario(ConfiguracaoGuardian(maxFalhasConsecutivas = 3, duracaoPausaMs = 0))
        c.iniciar()
        var ultimo: ResultadoDaAnalise? = null
        for (i in 1..3) {
            ultimo = c.gerenciador.analisarPublicacao(post("p$i", incerta))
            if (ultimo is ResultadoDaAnalise.Incerta) c.gerenciador.ignorar()
        }
        if (ultimo !is ResultadoDaAnalise.Interrompida) fail("Deveria interromper, mas foi $ultimo")
        assertEquals(MotivoBloqueio.FALHAS_CONSECUTIVAS, ultimo.motivo)
        assertEquals(EstadoAssistente.ERROR, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.SESSAO_INTERROMPIDA))
    }

    @Test
    fun publicacoesRepetidasPorTextoSaoIgnoradasERegistradas() {
        val c = Cenario()
        c.iniciar()
        val texto = "um texto bem longo sobre o treino de hoje na academia com a turma"
        val primeira = c.gerenciador.analisarPublicacao(post("a", texto = texto))
        assertTrue(primeira is ResultadoDaAnalise.SugestaoDeCurtida)
        c.gerenciador.ignorar()
        val segunda = c.gerenciador.analisarPublicacao(post("b", texto = texto))
        if (segunda !is ResultadoDaAnalise.Ignorada) fail("Deveria ser ignorada, mas foi $segunda")
        assertEquals(MotivoBloqueioConteudo.REPETIDA, segunda.motivo)
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.PUBLICACAO_REPETIDA))
    }

    @Test
    fun anunciosSaoFiltradosSemInteracao() {
        val c = Cenario()
        c.iniciar()
        val r = c.gerenciador.analisarPublicacao(
            PublicacaoObservada("ad", "Patrocinado: suplemento", naoCurtida, ehAnuncio = true)
        )
        if (r !is ResultadoDaAnalise.Ignorada) fail("Deveria ser ignorada, mas foi $r")
        assertEquals(MotivoBloqueioConteudo.ANUNCIO, r.motivo)
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.PUBLICACAO_IGNORADA))
    }

    @Test
    fun limiteDePublicacoesEncerraASessaoComoConcluida() {
        val c = Cenario(ConfiguracaoGuardian(maxPublicacoesPorSessao = 2, duracaoPausaMs = 0))
        c.iniciar()
        for (i in 1..2) {
            c.gerenciador.analisarPublicacao(post("p$i", jaCurtida))
            c.gerenciador.ignorar()
        }
        val r = c.gerenciador.analisarPublicacao(post("p3"))
        if (r !is ResultadoDaAnalise.Interrompida) fail("Deveria interromper, mas foi $r")
        assertEquals(MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, r.motivo)
        assertEquals(EstadoAssistente.STOPPED, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.SESSAO_CONCLUIDA))
        assertEquals(0, c.contar(TipoEvento.SESSAO_INTERROMPIDA))
        assertTrue(c.gerenciador.analisarPublicacao(post("p4")) is ResultadoDaAnalise.Recusada)
    }

    @Test
    fun reinicioAposParadaExigeAutorizacao() {
        val c = Cenario(ConfiguracaoGuardian(maxPublicacoesPorSessao = 1, duracaoPausaMs = 0))
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1", jaCurtida))
        c.gerenciador.ignorar()
        c.gerenciador.analisarPublicacao(post("p2"))
        assertEquals(EstadoAssistente.STOPPED, c.gerenciador.estado)
        assertTrue(c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = false) is ResultadoComando.Recusado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true))
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
    }

    @Test
    fun avisoDeRestricaoInterrompeTudoEBloqueiaOReinicioAutomatico() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        val r = c.gerenciador.analisarTextosDeAviso(listOf("Ação bloqueada", "Tente novamente mais tarde"))
        assertTrue(r.detectada)
        assertEquals(EstadoAssistente.RESTRICTION_DETECTED, c.gerenciador.estado)
        assertTrue(c.gerenciador.confirmarCurtida("p1", naoCurtida) is ResultadoConfirmacao.Recusada)
        assertEquals(1, c.contar(TipoEvento.ALERTA_DE_RESTRICAO))
        assertEquals(1, c.contar(TipoEvento.SESSAO_INTERROMPIDA))
        assertEquals(0, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
        assertTrue(c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true) is ResultadoComando.Recusado)
        assertEquals(
            ResultadoComando.Aceito,
            c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true, contaVerificadaPeloUsuario = true)
        )
    }

    @Test
    fun textosNormaisDeDialogoNaoDisparamRestricao() {
        val c = Cenario()
        c.iniciar()
        assertFalse(c.gerenciador.analisarTextosDeAviso(listOf("Curtir", "Responder", "Seguir")).detectada)
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
    }

    @Test
    fun botaoDeEmergenciaPara() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        val r = c.gerenciador.acionarEmergencia()
        assertTrue(r is ResultadoComando.Interrompido)
        assertEquals(EstadoAssistente.STOPPED, c.gerenciador.estado)
        assertTrue(c.gerenciador.confirmarCurtida("p1", naoCurtida) is ResultadoConfirmacao.Recusada)
        assertEquals(1, c.contar(TipoEvento.SESSAO_INTERROMPIDA))
    }

    @Test
    fun pausaDoUsuarioBloqueiaAnaliseAteContinuar() {
        val c = Cenario()
        c.iniciar()
        assertEquals(ResultadoComando.Aceito, c.gerenciador.pausar())
        assertTrue(c.gerenciador.analisarPublicacao(post("p1")) is ResultadoDaAnalise.Recusada)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.continuar())
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
    }

    @Test
    fun pausaObrigatoriaDoGuardianSoTerminaDepoisDoDescanso() {
        val c = Cenario(ConfiguracaoGuardian(intervaloEntrePausasMs = 60_000, duracaoPausaMs = 30_000, duracaoMaximaSessaoMs = 10_000_000))
        c.iniciar()
        c.relogio.avancar(61_000)
        val r = c.gerenciador.analisarPublicacao(post("p1"))
        assertTrue(r is ResultadoDaAnalise.PausaObrigatoria)
        assertEquals(EstadoAssistente.PAUSED, c.gerenciador.estado)
        c.relogio.avancar(10_000)
        assertTrue(c.gerenciador.continuar() is ResultadoComando.PausaObrigatoria)
        c.relogio.avancar(21_000)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.continuar())
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
    }

    @Test
    fun sairDoThreadsSuspendeECancelaConfirmacaoPendente() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.usuarioSaiuDoThreads("Tela bloqueada"))
        assertEquals(EstadoAssistente.PAUSED, c.gerenciador.estado)
        assertTrue(c.gerenciador.confirmarCurtida("p1", naoCurtida) is ResultadoConfirmacao.Recusada)
        assertEquals(1, c.contar(TipoEvento.INTERRUPCAO_EXTERNA))
        assertEquals(0, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
    }

    @Test
    fun navegacaoAvancaESemProgressoRepetidoViraLoop() {
        val c = Cenario(ConfiguracaoGuardian(maxNavegacoesSemProgresso = 3, duracaoPausaMs = 0))
        c.iniciar()
        assertEquals(ResultadoComando.Aceito, c.gerenciador.solicitarNavegacao())
        assertEquals(EstadoAssistente.NAVIGATION_REQUESTED, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.navegacaoConcluida(progrediu = true))
        var ultimo: ResultadoComando = ResultadoComando.Aceito
        for (i in 1..3) {
            c.gerenciador.solicitarNavegacao()
            ultimo = c.gerenciador.navegacaoConcluida(progrediu = false)
        }
        if (ultimo !is ResultadoComando.Interrompido) fail("Deveria detectar loop, mas foi $ultimo")
        assertEquals(MotivoBloqueio.LOOP_DETECTADO, ultimo.motivo)
        assertEquals(EstadoAssistente.ERROR, c.gerenciador.estado)
    }

    @Test
    fun carregamentoVoltaParaAnalise() {
        val c = Cenario()
        c.iniciar()
        assertEquals(ResultadoComando.Aceito, c.gerenciador.carregamentoIniciado())
        assertEquals(EstadoAssistente.LOADING, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.carregamentoConcluido())
        assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
    }

    @Test
    fun mudancasDeInterfaceInesperadasInterrompem() {
        val c = Cenario(ConfiguracaoGuardian(maxMudancasInesperadas = 2, duracaoPausaMs = 0))
        c.iniciar()
        assertEquals(ResultadoComando.Aceito, c.gerenciador.interfaceMudouInesperadamente())
        val r = c.gerenciador.interfaceMudouInesperadamente()
        assertTrue(r is ResultadoComando.Interrompido)
        assertEquals(EstadoAssistente.ERROR, c.gerenciador.estado)
    }

    @Test
    fun limiteDeCurtidasPorSessaoRecusaMasPermiteContinuarRevisando() {
        val c = Cenario(ConfiguracaoGuardian(maxCurtidasPorSessao = 1, duracaoPausaMs = 0))
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1"))
        assertTrue(c.gerenciador.confirmarCurtida("p1", naoCurtida) is ResultadoConfirmacao.LiberarCurtida)
        c.gerenciador.registrarResultadoDaCurtida(true)
        c.gerenciador.analisarPublicacao(post("p2"))
        assertTrue(c.gerenciador.confirmarCurtida("p2", naoCurtida) is ResultadoConfirmacao.Recusada)
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, c.gerenciador.estado)
        assertEquals(ResultadoComando.Aceito, c.gerenciador.ignorar())
        assertEquals(1, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
    }

    @Test
    fun falhasNoToqueSaoRegistradasEInterrompemAposOLimite() {
        val c = Cenario(ConfiguracaoGuardian(maxFalhasConsecutivas = 3, duracaoPausaMs = 0))
        c.iniciar()
        var ultimo: ResultadoComando = ResultadoComando.Aceito
        for (i in 1..3) {
            c.gerenciador.analisarPublicacao(post("p$i"))
            c.gerenciador.confirmarCurtida("p$i", naoCurtida)
            ultimo = c.gerenciador.registrarResultadoDaCurtida(sucesso = false)
        }
        assertTrue(ultimo is ResultadoComando.Interrompido)
        assertEquals(3, c.contar(TipoEvento.FALHA_NA_ACAO))
        assertEquals(EstadoAssistente.ERROR, c.gerenciador.estado)
    }

    @Test
    fun desistirDaCurtidaNaoContaComoFalha() {
        val c = Cenario(ConfiguracaoGuardian(maxFalhasConsecutivas = 2, duracaoPausaMs = 0))
        c.iniciar()
        for (i in 1..3) {
            c.gerenciador.analisarPublicacao(post("p$i"))
            assertTrue(c.gerenciador.confirmarCurtida("p$i", naoCurtida) is ResultadoConfirmacao.LiberarCurtida)
            assertEquals(ResultadoComando.Aceito, c.gerenciador.desistirDaCurtida())
            assertEquals(EstadoAssistente.ANALYZING, c.gerenciador.estado)
        }
        assertEquals(0, c.contar(TipoEvento.FALHA_NA_ACAO))
        assertTrue(c.gerenciador.desistirDaCurtida() is ResultadoComando.Recusado)
    }

    @Test
    fun restricaoPendenteDeUmaExecucaoAnteriorContinuaBloqueandoOReinicio() {
        val c = Cenario()
        c.gerenciador.restaurarRestricaoPendente()
        assertEquals(EstadoAssistente.RESTRICTION_DETECTED, c.gerenciador.estado)
        assertTrue(c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true) is ResultadoComando.Recusado)
        assertEquals(
            ResultadoComando.Aceito,
            c.gerenciador.iniciar(ConfiguracaoSessao(), autorizadoPeloUsuario = true, contaVerificadaPeloUsuario = true)
        )
    }

    @Test
    fun avisoDoGuardianFicaDisponivel() {
        val c = Cenario(ConfiguracaoGuardian(maxPublicacoesPorSessao = 5, avisoPercentual = 80, duracaoPausaMs = 0))
        c.iniciar()
        for (i in 1..3) {
            c.gerenciador.analisarPublicacao(post("p$i", jaCurtida))
            c.gerenciador.ignorar()
        }
        assertNull(c.gerenciador.avisoAtual)
        c.gerenciador.analisarPublicacao(post("p4", jaCurtida))
        assertNotNull(c.gerenciador.avisoAtual)
    }

    @Test
    fun encerrarPeloUsuarioContaComoSessaoConcluida() {
        val c = Cenario()
        c.iniciar()
        assertEquals(ResultadoComando.Aceito, c.gerenciador.encerrar())
        assertEquals(EstadoAssistente.STOPPED, c.gerenciador.estado)
        assertEquals(1, c.contar(TipoEvento.SESSAO_CONCLUIDA))
    }

    @Test
    fun modoLaboratorioMarcaOsEventosComoLaboratorio() {
        val c = Cenario(origem = OrigemDados.LABORATORIO)
        c.iniciar(ModoDeFuncionamento.LABORATORIO)
        c.gerenciador.analisarPublicacao(post("p1"))
        val eventos = c.repositorio.listar(0, Long.MAX_VALUE)
        assertTrue(eventos.isNotEmpty())
        assertTrue(eventos.all { it.origem == OrigemDados.LABORATORIO })
    }

    @Test
    fun otextoDasPublicacoesNuncaEhGravado() {
        val c = Cenario()
        c.iniciar()
        c.gerenciador.analisarPublicacao(post("p1", texto = "conteudo secreto do treino de ninguem"))
        c.gerenciador.confirmarCurtida("p1", naoCurtida)
        val tudo = c.repositorio.listar(0, Long.MAX_VALUE).joinToString("\n") { it.toString() }
        assertFalse(tudo.contains("secreto"))
        assertFalse(tudo.contains("conteudo"))
    }

    /**
     * Sessão simulada prolongada com ações aleatórias. Invariantes: nenhuma curtida é liberada
     * sem um evento de confirmação correspondente, e os limites por sessão nunca são excedidos.
     */
    @Test
    fun simulacaoProlongadaMantemAsInvariantesDeSeguranca() {
        val config = ConfiguracaoGuardian(
            maxPublicacoesPorSessao = 25, maxCurtidasPorSessao = 5, limiteDiarioPublicacoes = 100_000,
            limiteDiarioTempoMs = 1_000_000_000L, duracaoMaximaSessaoMs = 10_000_000L,
            intervaloEntrePausasMs = 3 * 60_000L, duracaoPausaMs = 20_000L
        )
        val c = Cenario(config)
        val aleatorio = Random(7)
        var liberadas = 0
        var sessoes = 0
        var contadorDePosts = 0
        val evidenciasPossiveis = listOf(naoCurtida, jaCurtida, incerta, emptyList())

        repeat(20_000) {
            c.relogio.avancar(aleatorio.nextLong(500, 6_000))
            when (aleatorio.nextInt(12)) {
                0 -> if (c.gerenciador.iniciar(ConfiguracaoSessao(ModoDeFuncionamento.REVISAO_RAPIDA), true) == ResultadoComando.Aceito) sessoes++
                1 -> c.gerenciador.ignorar()
                2 -> c.gerenciador.solicitarNavegacao()
                3 -> c.gerenciador.navegacaoConcluida(aleatorio.nextBoolean())
                4 -> c.gerenciador.pausar()
                5 -> c.gerenciador.continuar()
                6 -> {
                    val r = c.gerenciador.confirmarCurtida("p$contadorDePosts", evidenciasPossiveis[aleatorio.nextInt(4)])
                    if (r is ResultadoConfirmacao.LiberarCurtida) liberadas++
                }
                7 -> c.gerenciador.registrarResultadoDaCurtida(aleatorio.nextBoolean())
                else -> {
                    contadorDePosts++
                    c.gerenciador.analisarPublicacao(post("p$contadorDePosts", evidenciasPossiveis[aleatorio.nextInt(4)]))
                }
            }
            if (c.gerenciador.estado == EstadoAssistente.USER_CONFIRMED) {
                assertTrue(c.contar(TipoEvento.CURTIDA_CONFIRMADA) >= 1)
            }
            assertEquals(liberadas, c.contar(TipoEvento.CURTIDA_CONFIRMADA))
        }
        assertTrue(sessoes >= 1)
        assertTrue(liberadas <= config.maxCurtidasPorSessao * sessoes)
    }
}
