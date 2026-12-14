package br.com.threadsmart.core

import br.com.threadsmart.core.navegacao.EstadoAssistente
import br.com.threadsmart.core.navegacao.EventoAssistente
import br.com.threadsmart.core.navegacao.MaquinaDeEstados
import br.com.threadsmart.core.navegacao.ResultadoTransicao
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class MaquinaDeEstadosTest {

    private fun MaquinaDeEstados.aceitar(evento: EventoAssistente): ResultadoTransicao.Aceita {
        val resultado = processar(evento)
        if (resultado !is ResultadoTransicao.Aceita) fail("Evento $evento deveria ser aceito, mas foi $resultado")
        return resultado
    }

    private fun MaquinaDeEstados.recusar(evento: EventoAssistente) {
        val antes = estadoAtual
        val resultado = processar(evento)
        assertTrue(resultado is ResultadoTransicao.Recusada, "Evento $evento deveria ser recusado em $antes")
        assertEquals(antes, estadoAtual)
    }

    @Test
    fun fluxoCompletoDeCurtidaConfirmada() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.aceitar(EventoAssistente.PublicacaoDetectada)
        m.aceitar(EventoAssistente.ConfirmacaoSolicitada)
        assertEquals(EstadoAssistente.AWAITING_CONFIRMATION, m.estadoAtual)
        m.aceitar(EventoAssistente.UsuarioConfirmou)
        assertEquals(EstadoAssistente.USER_CONFIRMED, m.estadoAtual)
        m.aceitar(EventoAssistente.AcaoConcluida)
        assertEquals(EstadoAssistente.ANALYZING, m.estadoAtual)
    }

    @Test
    fun confirmacaoSoEhPossivelDepoisDeSolicitada() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.recusar(EventoAssistente.UsuarioConfirmou)
        m.aceitar(EventoAssistente.PublicacaoDetectada)
        m.recusar(EventoAssistente.UsuarioConfirmou)
        m.aceitar(EventoAssistente.UsuarioIgnorou)
        m.recusar(EventoAssistente.UsuarioConfirmou)
    }

    @Test
    fun publicacaoJaCurtidaNaoPodeSerConfirmada() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.aceitar(EventoAssistente.PublicacaoJaCurtida)
        m.recusar(EventoAssistente.ConfirmacaoSolicitada)
        m.recusar(EventoAssistente.UsuarioConfirmou)
    }

    @Test
    fun restricaoBloqueiaTudoAteReinicioAutorizado() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        val r = m.aceitar(EventoAssistente.RestricaoDetectada)
        assertTrue(r.cancelarTarefasPendentes)
        m.recusar(EventoAssistente.Continuar)
        m.recusar(EventoAssistente.IniciarAnalise)
        m.recusar(EventoAssistente.PublicacaoDetectada)
        m.recusar(EventoAssistente.Reiniciar(autorizadoPeloUsuario = false))
        m.aceitar(EventoAssistente.Reiniciar(autorizadoPeloUsuario = true))
        assertEquals(EstadoAssistente.IDLE, m.estadoAtual)
    }

    @Test
    fun pausarCancelaTarefasEContinuarRetomaAnalise() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.aceitar(EventoAssistente.PublicacaoDetectada)
        m.aceitar(EventoAssistente.ConfirmacaoSolicitada)
        val pausa = m.aceitar(EventoAssistente.Pausar)
        assertTrue(pausa.cancelarTarefasPendentes)
        m.recusar(EventoAssistente.UsuarioConfirmou)
        m.aceitar(EventoAssistente.Continuar)
        assertEquals(EstadoAssistente.ANALYZING, m.estadoAtual)
    }

    @Test
    fun naoEhPossivelPausarOuContinuarForaDoMomentoCerto() {
        val m = MaquinaDeEstados()
        m.recusar(EventoAssistente.Pausar)
        m.recusar(EventoAssistente.Continuar)
    }

    @Test
    fun erroExigeReinicioAutorizado() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.aceitar(EventoAssistente.ErroOcorrido)
        assertEquals(EstadoAssistente.ERROR, m.estadoAtual)
        m.recusar(EventoAssistente.ErroOcorrido)
        m.recusar(EventoAssistente.Continuar)
        m.aceitar(EventoAssistente.Reiniciar(true))
    }

    @Test
    fun encerrarFuncionaDeQualquerEstadoExcetoParado() {
        for (estado in EstadoAssistente.entries) {
            val m = MaquinaDeEstados(estado)
            if (estado == EstadoAssistente.STOPPED) {
                m.recusar(EventoAssistente.Encerrar)
            } else {
                val r = m.aceitar(EventoAssistente.Encerrar)
                assertTrue(r.cancelarTarefasPendentes)
                assertEquals(EstadoAssistente.STOPPED, m.estadoAtual)
            }
        }
    }

    @Test
    fun restricaoEPossivelDeQualquerEstadoExcetoParadoOuJaRestrito() {
        for (estado in EstadoAssistente.entries) {
            val m = MaquinaDeEstados(estado)
            val r = m.processar(EventoAssistente.RestricaoDetectada)
            val deveAceitar = estado != EstadoAssistente.STOPPED && estado != EstadoAssistente.RESTRICTION_DETECTED
            assertEquals(deveAceitar, r is ResultadoTransicao.Aceita, "Estado $estado")
        }
    }

    @Test
    fun usuarioConfirmouSoEhAceitoEmAguardandoConfirmacao() {
        for (estado in EstadoAssistente.entries) {
            val m = MaquinaDeEstados(estado)
            val r = m.processar(EventoAssistente.UsuarioConfirmou)
            assertEquals(estado == EstadoAssistente.AWAITING_CONFIRMATION, r is ResultadoTransicao.Aceita, "Estado $estado")
        }
    }

    @Test
    fun navegacaoECarregamentoVoltamParaAnalise() {
        val m = MaquinaDeEstados()
        m.aceitar(EventoAssistente.IniciarAnalise)
        m.aceitar(EventoAssistente.NavegacaoSolicitada)
        m.aceitar(EventoAssistente.CarregamentoIniciado)
        m.aceitar(EventoAssistente.CarregamentoConcluido)
        assertEquals(EstadoAssistente.ANALYZING, m.estadoAtual)
    }

    @Test
    fun ouvintesRecebemTransicoesNaOrdemSemBuracos() {
        val m = MaquinaDeEstados()
        val recebidas = CopyOnWriteArrayList<ResultadoTransicao.Aceita>()
        m.adicionarOuvinte { recebidas.add(it) }
        val eventos = listOf(
            EventoAssistente.IniciarAnalise, EventoAssistente.PublicacaoDetectada,
            EventoAssistente.UsuarioIgnorou, EventoAssistente.Encerrar
        )
        eventos.forEach { m.processar(it) }
        assertEquals(4, recebidas.size)
        for (i in 1 until recebidas.size) assertEquals(recebidas[i - 1].atual, recebidas[i].anterior)
    }

    @Test
    fun processamentoConcorrenteNuncaProduzTransicoesIntercaladas() {
        val m = MaquinaDeEstados()
        val recebidas = CopyOnWriteArrayList<ResultadoTransicao.Aceita>()
        m.adicionarOuvinte { recebidas.add(it) }
        val eventos = listOf(
            EventoAssistente.IniciarAnalise, EventoAssistente.PublicacaoDetectada,
            EventoAssistente.ConfirmacaoSolicitada, EventoAssistente.UsuarioConfirmou,
            EventoAssistente.AcaoConcluida, EventoAssistente.UsuarioIgnorou,
            EventoAssistente.NavegacaoSolicitada, EventoAssistente.NavegacaoConcluida,
            EventoAssistente.Pausar, EventoAssistente.Continuar
        )
        val largada = CountDownLatch(1)
        val falhas = CopyOnWriteArrayList<Throwable>()
        val threads = List(6) { indice ->
            thread {
                try {
                    largada.await()
                    repeat(5_000) { passo -> m.processar(eventos[(passo + indice) % eventos.size]) }
                } catch (e: Throwable) {
                    falhas.add(e)
                }
            }
        }
        largada.countDown()
        threads.forEach { it.join() }
        assertTrue(falhas.isEmpty(), "Falhas em threads: $falhas")
        assertTrue(recebidas.isNotEmpty())
        val lista = recebidas.toList()
        for (i in 1 until lista.size) assertEquals(lista[i - 1].atual, lista[i].anterior, "Cadeia quebrada em $i")
        assertEquals(lista.last().atual, m.estadoAtual)
    }
}
