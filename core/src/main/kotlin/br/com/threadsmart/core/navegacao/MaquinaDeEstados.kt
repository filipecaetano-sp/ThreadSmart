package br.com.threadsmart.core.navegacao

import java.util.concurrent.CopyOnWriteArrayList

/** Estados do assistente. */
enum class EstadoAssistente {
    IDLE,
    ANALYZING,
    POST_DETECTED,
    ALREADY_LIKED,
    AWAITING_CONFIRMATION,
    USER_CONFIRMED,
    NAVIGATION_REQUESTED,
    LOADING,
    PAUSED,
    RESTRICTION_DETECTED,
    ERROR,
    STOPPED
}

/** Eventos que podem mover a máquina de estados. */
sealed interface EventoAssistente {
    data object IniciarAnalise : EventoAssistente
    data object PublicacaoDetectada : EventoAssistente
    data object PublicacaoJaCurtida : EventoAssistente
    data object ConfirmacaoSolicitada : EventoAssistente
    data object UsuarioConfirmou : EventoAssistente
    data object UsuarioIgnorou : EventoAssistente
    data object AcaoConcluida : EventoAssistente
    data object NavegacaoSolicitada : EventoAssistente
    data object NavegacaoConcluida : EventoAssistente
    data object CarregamentoIniciado : EventoAssistente
    data object CarregamentoConcluido : EventoAssistente
    data object Pausar : EventoAssistente
    data object Continuar : EventoAssistente
    data object RestricaoDetectada : EventoAssistente
    data object ErroOcorrido : EventoAssistente
    data object Encerrar : EventoAssistente

    /** Só é aceito se o usuário autorizou explicitamente; nunca há reinício automático. */
    data class Reiniciar(val autorizadoPeloUsuario: Boolean) : EventoAssistente
}

sealed interface ResultadoTransicao {
    /** [cancelarTarefasPendentes] indica que rolagens, toques e análises em andamento devem ser cancelados. */
    data class Aceita(
        val anterior: EstadoAssistente,
        val atual: EstadoAssistente,
        val cancelarTarefasPendentes: Boolean
    ) : ResultadoTransicao

    data class Recusada(
        val estado: EstadoAssistente,
        val evento: EventoAssistente,
        val motivo: String
    ) : ResultadoTransicao
}

/** Tabela de transições pura (sem estado), fácil de testar de forma exaustiva. */
object TabelaDeTransicoes {
    private val estadosAtivos = setOf(
        EstadoAssistente.ANALYZING,
        EstadoAssistente.POST_DETECTED,
        EstadoAssistente.ALREADY_LIKED,
        EstadoAssistente.AWAITING_CONFIRMATION,
        EstadoAssistente.USER_CONFIRMED,
        EstadoAssistente.NAVIGATION_REQUESTED,
        EstadoAssistente.LOADING
    )

    private val estadosBloqueados = setOf(
        EstadoAssistente.RESTRICTION_DETECTED,
        EstadoAssistente.ERROR,
        EstadoAssistente.STOPPED
    )

    private val estadosQueCancelamTarefas = estadosBloqueados + setOf(
        EstadoAssistente.PAUSED,
        EstadoAssistente.IDLE
    )

    fun cancelaTarefas(destino: EstadoAssistente): Boolean = destino in estadosQueCancelamTarefas

    /** Retorna o próximo estado, ou null se a transição não for permitida. */
    fun proximo(estado: EstadoAssistente, evento: EventoAssistente): EstadoAssistente? {
        // Regras globais: restrição, erro, encerramento, pausa e reinício valem em vários estados.
        when (evento) {
            EventoAssistente.Encerrar ->
                return if (estado == EstadoAssistente.STOPPED) null else EstadoAssistente.STOPPED
            EventoAssistente.RestricaoDetectada ->
                return if (estado == EstadoAssistente.STOPPED || estado == EstadoAssistente.RESTRICTION_DETECTED) {
                    null
                } else {
                    EstadoAssistente.RESTRICTION_DETECTED
                }
            EventoAssistente.ErroOcorrido ->
                return if (estado in estadosBloqueados) null else EstadoAssistente.ERROR
            EventoAssistente.Pausar ->
                return if (estado in estadosAtivos) EstadoAssistente.PAUSED else null
            EventoAssistente.Continuar ->
                return if (estado == EstadoAssistente.PAUSED) EstadoAssistente.ANALYZING else null
            is EventoAssistente.Reiniciar ->
                return if (evento.autorizadoPeloUsuario && estado in estadosBloqueados) EstadoAssistente.IDLE else null
            else -> Unit
        }

        return when (estado) {
            EstadoAssistente.IDLE -> when (evento) {
                EventoAssistente.IniciarAnalise -> EstadoAssistente.ANALYZING
                else -> null
            }
            EstadoAssistente.ANALYZING -> when (evento) {
                EventoAssistente.PublicacaoDetectada -> EstadoAssistente.POST_DETECTED
                EventoAssistente.PublicacaoJaCurtida -> EstadoAssistente.ALREADY_LIKED
                EventoAssistente.NavegacaoSolicitada -> EstadoAssistente.NAVIGATION_REQUESTED
                EventoAssistente.CarregamentoIniciado -> EstadoAssistente.LOADING
                else -> null
            }
            EstadoAssistente.POST_DETECTED -> when (evento) {
                EventoAssistente.ConfirmacaoSolicitada -> EstadoAssistente.AWAITING_CONFIRMATION
                EventoAssistente.UsuarioIgnorou -> EstadoAssistente.ANALYZING
                EventoAssistente.NavegacaoSolicitada -> EstadoAssistente.NAVIGATION_REQUESTED
                else -> null
            }
            EstadoAssistente.ALREADY_LIKED -> when (evento) {
                EventoAssistente.UsuarioIgnorou -> EstadoAssistente.ANALYZING
                EventoAssistente.NavegacaoSolicitada -> EstadoAssistente.NAVIGATION_REQUESTED
                else -> null
            }
            EstadoAssistente.AWAITING_CONFIRMATION -> when (evento) {
                EventoAssistente.UsuarioConfirmou -> EstadoAssistente.USER_CONFIRMED
                EventoAssistente.UsuarioIgnorou -> EstadoAssistente.ANALYZING
                EventoAssistente.NavegacaoSolicitada -> EstadoAssistente.NAVIGATION_REQUESTED
                else -> null
            }
            EstadoAssistente.USER_CONFIRMED -> when (evento) {
                EventoAssistente.AcaoConcluida -> EstadoAssistente.ANALYZING
                else -> null
            }
            EstadoAssistente.NAVIGATION_REQUESTED -> when (evento) {
                EventoAssistente.NavegacaoConcluida -> EstadoAssistente.ANALYZING
                EventoAssistente.CarregamentoIniciado -> EstadoAssistente.LOADING
                else -> null
            }
            EstadoAssistente.LOADING -> when (evento) {
                EventoAssistente.CarregamentoConcluido -> EstadoAssistente.ANALYZING
                else -> null
            }
            EstadoAssistente.PAUSED,
            EstadoAssistente.RESTRICTION_DETECTED,
            EstadoAssistente.ERROR,
            EstadoAssistente.STOPPED -> null
        }
    }
}

/**
 * Máquina de estados thread-safe: todos os eventos são processados em série, de modo que
 * nunca há duas transições concorrentes. Os ouvintes são chamados dentro da região crítica,
 * preservando a ordem exata das transições; eles devem ser rápidos e não bloquear.
 */
class MaquinaDeEstados(estadoInicial: EstadoAssistente = EstadoAssistente.IDLE) {
    private val trava = Any()
    private val ouvintes = CopyOnWriteArrayList<(ResultadoTransicao.Aceita) -> Unit>()

    @Volatile
    var estadoAtual: EstadoAssistente = estadoInicial
        private set

    fun adicionarOuvinte(ouvinte: (ResultadoTransicao.Aceita) -> Unit) {
        ouvintes.add(ouvinte)
    }

    fun removerOuvinte(ouvinte: (ResultadoTransicao.Aceita) -> Unit) {
        ouvintes.remove(ouvinte)
    }

    fun processar(evento: EventoAssistente): ResultadoTransicao = synchronized(trava) {
        val anterior = estadoAtual
        val proximo = TabelaDeTransicoes.proximo(anterior, evento)
            ?: return ResultadoTransicao.Recusada(
                anterior, evento, "Transição não permitida a partir de $anterior."
            )
        estadoAtual = proximo
        val aceita = ResultadoTransicao.Aceita(anterior, proximo, TabelaDeTransicoes.cancelaTarefas(proximo))
        ouvintes.forEach { it(aceita) }
        aceita
    }
}
