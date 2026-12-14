package br.com.threadsmart.core

import br.com.threadsmart.core.config.ConfiguracaoGuardian
import br.com.threadsmart.core.navegacao.EstadoAssistente
import br.com.threadsmart.core.navegacao.EventoAssistente
import br.com.threadsmart.core.navegacao.MaquinaDeEstados
import br.com.threadsmart.core.protecao.AccountGuardian
import br.com.threadsmart.core.protecao.CategoriaDeFalha
import br.com.threadsmart.core.protecao.DecisaoGuardian
import br.com.threadsmart.core.protecao.MotivoBloqueio
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

class AccountGuardianTest {
    private val relogio = RelogioFalso()

    /** Configuração sem pausas automáticas, para isolar cada regra nos testes. */
    private fun guardian(config: ConfiguracaoGuardian = ConfiguracaoGuardian(duracaoPausaMs = 0)) =
        AccountGuardian(config, relogio)

    private fun AccountGuardian.iniciar() {
        assertTrue(iniciarSessao(autorizadoPeloUsuario = true).liberado)
    }

    private fun DecisaoGuardian.motivo(): MotivoBloqueio? = (this as? DecisaoGuardian.Bloqueado)?.motivo

    @Test
    fun semSessaoIniciadaNadaEhLiberado() {
        val g = guardian()
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.registrarPublicacaoAnalisada("a").motivo())
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.registrarCurtidaConfirmada().motivo())
    }

    @Test
    fun iniciarSessaoSemAutorizacaoEhRecusado() {
        val g = guardian()
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.iniciarSessao(autorizadoPeloUsuario = false).motivo())
        assertFalse(g.instantaneo().sessaoAtiva)
    }

    @Test
    fun limiteDePublicacoesPorSessaoEhRespeitado() {
        val g = guardian(ConfiguracaoGuardian(maxPublicacoesPorSessao = 3, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarPublicacaoAnalisada("a").liberado)
        assertTrue(g.registrarPublicacaoAnalisada("b").liberado)
        assertTrue(g.registrarPublicacaoAnalisada("c").liberado)
        assertEquals(MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, g.registrarPublicacaoAnalisada("d").motivo())
        assertEquals(3, g.instantaneo().publicacoesSessao)
    }

    @Test
    fun avisoApareceAoAproximarDoLimite() {
        val g = guardian(ConfiguracaoGuardian(maxPublicacoesPorSessao = 10, avisoPercentual = 80, duracaoPausaMs = 0))
        g.iniciar()
        repeat(7) { assertTrue(g.registrarPublicacaoAnalisada("p$it") is DecisaoGuardian.Permitido) }
        assertTrue(g.registrarPublicacaoAnalisada("p7") is DecisaoGuardian.PermitidoComAviso)
    }

    @Test
    fun limiteDeCurtidasPorSessaoNaoEncerraAAnalise() {
        val g = guardian(ConfiguracaoGuardian(maxCurtidasPorSessao = 2, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarCurtidaConfirmada().liberado)
        assertTrue(g.registrarCurtidaConfirmada().liberado)
        assertEquals(MotivoBloqueio.LIMITE_CURTIDAS_SESSAO, g.registrarCurtidaConfirmada().motivo())
        assertTrue(g.registrarPublicacaoAnalisada("a").liberado)
        assertEquals(2, g.instantaneo().curtidasSessao)
    }

    @Test
    fun duracaoMaximaDaSessaoEhRespeitada() {
        val g = guardian(ConfiguracaoGuardian(duracaoMaximaSessaoMs = 60_000, intervaloEntrePausasMs = 10_000_000, duracaoPausaMs = 0))
        g.iniciar()
        relogio.avancar(59_000)
        assertTrue(g.registrarPublicacaoAnalisada("a").liberado)
        relogio.avancar(2_000)
        assertEquals(MotivoBloqueio.LIMITE_DURACAO_SESSAO, g.registrarPublicacaoAnalisada("b").motivo())
    }

    @Test
    fun pausaProgramadaEhExigidaENaoContaNoTempoDeSessao() {
        val g = guardian(
            ConfiguracaoGuardian(
                intervaloEntrePausasMs = 60_000, duracaoPausaMs = 30_000, duracaoMaximaSessaoMs = 10_000_000
            )
        )
        g.iniciar()
        relogio.avancar(61_000)
        val pausa = g.registrarPublicacaoAnalisada("a")
        if (pausa !is DecisaoGuardian.PausaNecessaria) fail("Deveria exigir pausa, mas foi $pausa")
        assertEquals(30_000L, pausa.restanteMs)
        relogio.avancar(10_000)
        assertTrue(g.verificar() is DecisaoGuardian.PausaNecessaria)
        relogio.avancar(21_000)
        assertTrue(g.registrarPublicacaoAnalisada("a").liberado)
        assertEquals(61_000L, g.instantaneo().tempoAtivoSessaoMs)
    }

    @Test
    fun limiteDiarioDePublicacoesValeEntreSessoes() {
        val g = guardian(ConfiguracaoGuardian(maxPublicacoesPorSessao = 5, limiteDiarioPublicacoes = 7, duracaoPausaMs = 0))
        g.iniciar()
        repeat(5) { assertTrue(g.registrarPublicacaoAnalisada("s1-$it").liberado) }
        assertEquals(MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, g.registrarPublicacaoAnalisada("x").motivo())
        g.iniciar()
        assertTrue(g.registrarPublicacaoAnalisada("s2-0").liberado)
        assertTrue(g.registrarPublicacaoAnalisada("s2-1").liberado)
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, g.registrarPublicacaoAnalisada("s2-2").motivo())
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, g.iniciarSessao(true).motivo())
    }

    @Test
    fun limiteDiarioDeTempoValeEntreSessoes() {
        val g = guardian(
            ConfiguracaoGuardian(limiteDiarioTempoMs = 100_000, intervaloEntrePausasMs = 10_000_000, duracaoPausaMs = 0)
        )
        g.iniciar()
        relogio.avancar(60_000)
        g.encerrarSessao()
        g.iniciar()
        relogio.avancar(41_000)
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_TEMPO, g.registrarPublicacaoAnalisada("a").motivo())
    }

    @Test
    fun contadoresDiariosZeramNaVirada() {
        val g = guardian(ConfiguracaoGuardian(maxPublicacoesPorSessao = 5, limiteDiarioPublicacoes = 5, duracaoPausaMs = 0))
        g.iniciar()
        repeat(5) { g.registrarPublicacaoAnalisada("a$it") }
        assertEquals(MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, g.registrarPublicacaoAnalisada("z").motivo())
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, g.iniciarSessao(true).motivo())
        relogio.dia += 1
        g.iniciar()
        assertTrue(g.registrarPublicacaoAnalisada("novo").liberado)
        assertEquals(1, g.instantaneo().publicacoesHoje)
    }

    @Test
    fun restricaoBloqueiaEExigeAutorizacaoEVerificacaoDaConta() {
        val g = guardian()
        g.iniciar()
        assertEquals(MotivoBloqueio.RESTRICAO_DETECTADA, g.registrarRestricao("Ação bloqueada").motivo())
        assertEquals(MotivoBloqueio.RESTRICAO_DETECTADA, g.registrarPublicacaoAnalisada("a").motivo())
        assertEquals(MotivoBloqueio.RESTRICAO_DETECTADA, g.registrarCurtidaConfirmada().motivo())
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.iniciarSessao(false).motivo())
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.iniciarSessao(true, contaVerificadaPeloUsuario = false).motivo())
        assertTrue(g.iniciarSessao(true, contaVerificadaPeloUsuario = true).liberado)
        assertTrue(g.registrarPublicacaoAnalisada("a").liberado)
    }

    @Test
    fun emergenciaInterrompeTudoImediatamente() {
        val g = guardian()
        g.iniciar()
        assertEquals(MotivoBloqueio.EMERGENCIA, g.acionarEmergencia().motivo())
        assertEquals(MotivoBloqueio.EMERGENCIA, g.registrarPublicacaoAnalisada("a").motivo())
        assertFalse(g.instantaneo().sessaoAtiva)
        assertEquals(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, g.iniciarSessao(false).motivo())
    }

    @Test
    fun falhasConsecutivasInterrompemEUmSucessoZeraAContagem() {
        val g = guardian(ConfiguracaoGuardian(maxFalhasConsecutivas = 3, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarFalha().liberado)
        assertTrue(g.registrarFalha().liberado)
        g.registrarSucesso()
        assertTrue(g.registrarFalha().liberado)
        assertTrue(g.registrarFalha().liberado)
        assertEquals(MotivoBloqueio.FALHAS_CONSECUTIVAS, g.registrarFalha().motivo())
    }

    @Test
    fun sucessoDeUmTipoDeFalhaNaoApagaAsFalhasDoOutro() {
        val g = guardian(ConfiguracaoGuardian(maxFalhasConsecutivas = 3, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarFalha(CategoriaDeFalha.ACAO).liberado)
        g.registrarSucesso(CategoriaDeFalha.RECONHECIMENTO)
        assertTrue(g.registrarFalha(CategoriaDeFalha.ACAO).liberado)
        g.registrarSucesso(CategoriaDeFalha.RECONHECIMENTO)
        assertEquals(MotivoBloqueio.FALHAS_CONSECUTIVAS, g.registrarFalha(CategoriaDeFalha.ACAO).motivo())
    }

    @Test
    fun sucessoDaMesmaCategoriaZeraSomenteEla() {
        val g = guardian(ConfiguracaoGuardian(maxFalhasConsecutivas = 2, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarFalha(CategoriaDeFalha.ACAO).liberado)
        assertTrue(g.registrarFalha(CategoriaDeFalha.RECONHECIMENTO).liberado)
        g.registrarSucesso(CategoriaDeFalha.ACAO)
        assertEquals(1, g.instantaneo().falhasConsecutivas)
        assertEquals(MotivoBloqueio.FALHAS_CONSECUTIVAS, g.registrarFalha(CategoriaDeFalha.RECONHECIMENTO).motivo())
    }

    @Test
    fun mudancasInesperadasDeInterfaceInterrompem() {
        val g = guardian(ConfiguracaoGuardian(maxMudancasInesperadas = 2, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarMudancaInesperadaDeInterface().liberado)
        assertEquals(MotivoBloqueio.INTERFACE_INESPERADA, g.registrarMudancaInesperadaDeInterface().motivo())
    }

    @Test
    fun mesmaPublicacaoRepetidaAcionaPrevencaoDeLoop() {
        val g = guardian(ConfiguracaoGuardian(maxRepeticoesConsecutivas = 3, duracaoPausaMs = 0))
        g.iniciar()
        repeat(3) { assertTrue(g.registrarPublicacaoAnalisada("mesma").liberado) }
        assertEquals(MotivoBloqueio.LOOP_DETECTADO, g.registrarPublicacaoAnalisada("mesma").motivo())
    }

    @Test
    fun vaiEVoltaEntrePoucasPublicacoesAcionaPrevencaoDeLoop() {
        val g = guardian(ConfiguracaoGuardian(maxPublicacoesPorSessao = 100, duracaoPausaMs = 0))
        g.iniciar()
        var bloqueio: MotivoBloqueio? = null
        for (i in 0 until 40) {
            bloqueio = g.registrarPublicacaoAnalisada(if (i % 2 == 0) "A" else "B").motivo()
            if (bloqueio != null) break
        }
        assertEquals(MotivoBloqueio.LOOP_DETECTADO, bloqueio)
    }

    @Test
    fun navegacoesSemProgressoAcionamPrevencaoDeLoop() {
        val g = guardian(ConfiguracaoGuardian(maxNavegacoesSemProgresso = 3, duracaoPausaMs = 0))
        g.iniciar()
        assertTrue(g.registrarNavegacaoSemProgresso().liberado)
        assertTrue(g.registrarNavegacaoSemProgresso().liberado)
        assertEquals(MotivoBloqueio.LOOP_DETECTADO, g.registrarNavegacaoSemProgresso().motivo())
    }

    @Test
    fun contadoresDoDiaRestauradosImpedemZerarOsLimitesReiniciando() {
        val config = ConfiguracaoGuardian(limiteDiarioPublicacoes = 50, limiteDiarioTempoMs = 600_000, duracaoPausaMs = 0)
        val novo = guardian(config)
        novo.restaurarContadoresDoDia(publicacoes = 50, tempoAtivoMs = 0)
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, novo.iniciarSessao(true).motivo())

        val porTempo = guardian(config)
        porTempo.restaurarContadoresDoDia(publicacoes = 0, tempoAtivoMs = 600_000)
        assertEquals(MotivoBloqueio.LIMITE_DIARIO_TEMPO, porTempo.iniciarSessao(true).motivo())
    }

    @Test
    fun restaurarContadoresNuncaDiminuiValoresJaContados() {
        val g = guardian(ConfiguracaoGuardian(limiteDiarioPublicacoes = 10, duracaoPausaMs = 0))
        g.iniciar()
        repeat(4) { g.registrarPublicacaoAnalisada("p$it") }
        g.restaurarContadoresDoDia(publicacoes = 1, tempoAtivoMs = 0)
        assertEquals(4, g.instantaneo().publicacoesHoje)
    }

    @Test
    fun configuracaoInvalidaEhRejeitada() {
        assertFailsWith<IllegalArgumentException> { ConfiguracaoGuardian(maxPublicacoesPorSessao = 0) }
        assertFailsWith<IllegalArgumentException> { ConfiguracaoGuardian(avisoPercentual = 0) }
        assertFailsWith<IllegalArgumentException> { ConfiguracaoGuardian(duracaoMaximaSessaoMs = -1) }
    }

    /**
     * Sessão simulada prolongada: 200 mil passos com o relógio avançando, publicações
     * aleatórias e eventos de erro. Garante que os limites nunca são excedidos, que o
     * laço sempre termina em bloqueio e que a máquina de estados acompanha o Guardian.
     */
    @Test
    fun sessaoSimuladaProlongadaNuncaExcedeLimitesENuncaFicaEmLoop() {
        val config = ConfiguracaoGuardian(
            maxPublicacoesPorSessao = 30, maxCurtidasPorSessao = 5, duracaoMaximaSessaoMs = 20 * 60_000L,
            intervaloEntrePausasMs = 4 * 60_000L, duracaoPausaMs = 30_000L, limiteDiarioPublicacoes = 100
        )
        val g = AccountGuardian(config, relogio)
        val maquina = MaquinaDeEstados()
        val aleatorio = Random(42)
        var sessoes = 0
        var publicacoesLiberadas = 0
        var curtidas = 0
        var passos = 0

        while (passos < 200_000) {
            val inicio = g.iniciarSessao(autorizadoPeloUsuario = true)
            if (!inicio.liberado) break
            sessoes++
            maquina.processar(EventoAssistente.IniciarAnalise)
            var sessaoEncerrada = false
            while (!sessaoEncerrada && passos < 200_000) {
                passos++
                relogio.avancar(aleatorio.nextLong(1_000, 9_000))
                val decisao = when (aleatorio.nextInt(10)) {
                    0 -> g.registrarFalha()
                    1 -> g.registrarCurtidaConfirmada().also { if (it.liberado) curtidas++ }
                    else -> g.registrarPublicacaoAnalisada("post-${aleatorio.nextInt(40)}").also {
                        if (it.liberado) publicacoesLiberadas++
                    }
                }
                if (decisao.liberado) g.registrarSucesso()
                if (decisao is DecisaoGuardian.Bloqueado && decisao.motivo != MotivoBloqueio.LIMITE_CURTIDAS_SESSAO) {
                    maquina.processar(EventoAssistente.Encerrar)
                    sessaoEncerrada = true
                }
                val foto = g.instantaneo()
                assertTrue(foto.publicacoesSessao <= config.maxPublicacoesPorSessao)
                assertTrue(foto.curtidasSessao <= config.maxCurtidasPorSessao)
                assertTrue(foto.publicacoesHoje <= config.limiteDiarioPublicacoes)
            }
            if (!sessaoEncerrada) break
            maquina.processar(EventoAssistente.Reiniciar(autorizadoPeloUsuario = true))
        }

        assertTrue(sessoes >= 1)
        assertTrue(passos < 200_000, "A simulação deveria terminar por bloqueio antes de 200 mil passos")
        assertTrue(publicacoesLiberadas <= config.limiteDiarioPublicacoes)
        assertTrue(curtidas <= config.maxCurtidasPorSessao * sessoes)
        assertEquals(EstadoAssistente.IDLE, maquina.estadoAtual)
    }
}
