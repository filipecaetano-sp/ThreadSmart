package br.com.threadsmart.core.protecao

import br.com.threadsmart.core.config.ConfiguracaoGuardian
import java.time.LocalDate
import java.util.ArrayDeque

/** Fonte de tempo injetável, para permitir testes determinísticos de sessões longas. */
interface Relogio {
    fun agoraMs(): Long

    /** Dia local como número de dias desde 1970-01-01; muda à meia-noite do fuso do aparelho. */
    fun diaLocal(): Long
}

object RelogioDoSistema : Relogio {
    override fun agoraMs(): Long = System.currentTimeMillis()
    override fun diaLocal(): Long = LocalDate.now().toEpochDay()
}

enum class MotivoBloqueio {
    LIMITE_PUBLICACOES_SESSAO,
    LIMITE_CURTIDAS_SESSAO,
    LIMITE_DURACAO_SESSAO,
    LIMITE_DIARIO_PUBLICACOES,
    LIMITE_DIARIO_TEMPO,
    FALHAS_CONSECUTIVAS,
    INTERFACE_INESPERADA,
    LOOP_DETECTADO,
    RESTRICAO_DETECTADA,
    EMERGENCIA,
    AGUARDANDO_AUTORIZACAO
}

sealed interface DecisaoGuardian {
    data object Permitido : DecisaoGuardian
    data class PermitidoComAviso(val mensagem: String) : DecisaoGuardian
    data class PausaNecessaria(val restanteMs: Long) : DecisaoGuardian
    data class Bloqueado(val motivo: MotivoBloqueio, val mensagem: String) : DecisaoGuardian

    val liberado: Boolean
        get() = this is Permitido || this is PermitidoComAviso
}

/** Tipos de falha contados separadamente: um acerto de um tipo não apaga as falhas do outro. */
enum class CategoriaDeFalha { RECONHECIMENTO, ACAO }

data class InstantaneoGuardian(
    val sessaoAtiva: Boolean,
    val publicacoesSessao: Int,
    val curtidasSessao: Int,
    val publicacoesHoje: Int,
    val tempoAtivoSessaoMs: Long,
    val falhasConsecutivas: Int,
    val bloqueio: MotivoBloqueio?
)

/**
 * Account Guardian: impede excesso de uso, continuidade diante de alertas e loops.
 *
 * Os limites são ferramentas de uso consciente e não garantem proteção contra restrições
 * da plataforma. Nenhuma operação é liberada sem uma sessão iniciada com autorização do usuário.
 */
class AccountGuardian(
    private val config: ConfiguracaoGuardian = ConfiguracaoGuardian(),
    private val relogio: Relogio = RelogioDoSistema
) {
    private class Bloqueio(val motivo: MotivoBloqueio, val mensagem: String)

    private var diaAtual = relogio.diaLocal()
    private var publicacoesHoje = 0
    private var tempoAtivoHojeMs = 0L

    private var sessaoAtiva = false
    private var inicioSessaoMs = 0L
    private var ultimoDescansoMs = 0L
    private var tempoPausadoMs = 0L
    private var pausaIniciadaEmMs: Long? = null

    private var publicacoesSessao = 0
    private var curtidasSessao = 0
    private var falhasDeReconhecimento = 0
    private var falhasDeAcao = 0
    private var mudancasInesperadas = 0
    private var navegacoesSemProgresso = 0
    private var repeticoesConsecutivas = 0
    private var ultimaPublicacaoId: String? = null
    private val recentes = ArrayDeque<String>()
    private var bloqueio: Bloqueio? = null

    /**
     * Inicia uma sessão. Exige autorização explícita do usuário; após restrição detectada,
     * exige também a confirmação de que a conta foi verificada pelos canais oficiais.
     */
    @Synchronized
    fun iniciarSessao(
        autorizadoPeloUsuario: Boolean,
        contaVerificadaPeloUsuario: Boolean = false
    ): DecisaoGuardian {
        sincronizarDia()
        val agora = relogio.agoraMs()
        if (!autorizadoPeloUsuario) {
            return Bloqueado(MotivoBloqueio.AGUARDANDO_AUTORIZACAO, "O início da sessão exige autorização do usuário.")
        }
        val atual = bloqueio
        if (atual != null && atual.motivo == MotivoBloqueio.RESTRICAO_DETECTADA && !contaVerificadaPeloUsuario) {
            return Bloqueado(
                MotivoBloqueio.AGUARDANDO_AUTORIZACAO,
                "Verifique a situação da conta pelos canais oficiais antes de reiniciar."
            )
        }
        if (publicacoesHoje >= config.limiteDiarioPublicacoes) {
            return Bloqueado(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, "Limite diário de publicações atingido.")
        }
        val tempoHoje = tempoAtivoHojeMs + tempoAtivoSessao(agora)
        if (tempoHoje >= config.limiteDiarioTempoMs) {
            return Bloqueado(MotivoBloqueio.LIMITE_DIARIO_TEMPO, "Limite diário de tempo de uso atingido.")
        }

        finalizarSessao(agora)
        publicacoesSessao = 0
        curtidasSessao = 0
        falhasDeReconhecimento = 0
        falhasDeAcao = 0
        mudancasInesperadas = 0
        navegacoesSemProgresso = 0
        repeticoesConsecutivas = 0
        ultimaPublicacaoId = null
        recentes.clear()
        tempoPausadoMs = 0L
        pausaIniciadaEmMs = null
        bloqueio = null
        sessaoAtiva = true
        inicioSessaoMs = agora
        ultimoDescansoMs = agora
        return DecisaoGuardian.Permitido
    }

    @Synchronized
    fun encerrarSessao() {
        finalizarSessao(relogio.agoraMs())
    }

    /**
     * Restaura os contadores do dia a partir do histórico (por exemplo, depois que o processo foi encerrado
     * pelo sistema). Assim, os limites diários não podem ser "zerados" reiniciando o aplicativo.
     * Nunca diminui valores já contados.
     */
    @Synchronized
    fun restaurarContadoresDoDia(publicacoes: Int, tempoAtivoMs: Long) {
        sincronizarDia()
        publicacoesHoje = maxOf(publicacoesHoje, publicacoes.coerceAtLeast(0))
        tempoAtivoHojeMs = maxOf(tempoAtivoHojeMs, tempoAtivoMs.coerceAtLeast(0L))
    }

    /** Verifica limites de tempo e pausas sem registrar nenhuma atividade. */
    @Synchronized
    fun verificar(): DecisaoGuardian {
        sincronizarDia()
        return preCondicoes(relogio.agoraMs()) ?: DecisaoGuardian.Permitido
    }

    @Synchronized
    fun registrarPublicacaoAnalisada(idPublicacao: String): DecisaoGuardian {
        sincronizarDia()
        val agora = relogio.agoraMs()
        preCondicoes(agora)?.let { return it }

        if (publicacoesSessao >= config.maxPublicacoesPorSessao) {
            return bloquear(MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, "Limite de publicações da sessão atingido.")
        }
        if (publicacoesHoje >= config.limiteDiarioPublicacoes) {
            return bloquear(MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, "Limite diário de publicações atingido.")
        }
        publicacoesSessao++
        publicacoesHoje++

        if (idPublicacao == ultimaPublicacaoId) {
            repeticoesConsecutivas++
        } else {
            repeticoesConsecutivas = 1
            navegacoesSemProgresso = 0
        }
        ultimaPublicacaoId = idPublicacao
        recentes.addLast(idPublicacao)
        if (recentes.size > JANELA_LOOP) recentes.removeFirst()

        val repetindoMesma = repeticoesConsecutivas > config.maxRepeticoesConsecutivas
        val alternandoPoucas = recentes.size == JANELA_LOOP && recentes.toSet().size <= 2
        if (repetindoMesma || alternandoPoucas) {
            return bloquear(MotivoBloqueio.LOOP_DETECTADO, "Possível loop: as mesmas publicações continuam aparecendo.")
        }

        val limiarAviso = (config.maxPublicacoesPorSessao * config.avisoPercentual + 99) / 100
        if (publicacoesSessao >= limiarAviso) {
            return DecisaoGuardian.PermitidoComAviso(
                "Você analisou $publicacoesSessao de ${config.maxPublicacoesPorSessao} publicações desta sessão."
            )
        }
        return DecisaoGuardian.Permitido
    }

    /** Deve ser chamado apenas depois que o usuário confirmou a curtida. */
    @Synchronized
    fun registrarCurtidaConfirmada(): DecisaoGuardian {
        sincronizarDia()
        preCondicoes(relogio.agoraMs())?.let { return it }
        if (curtidasSessao >= config.maxCurtidasPorSessao) {
            return DecisaoGuardian.Bloqueado(
                MotivoBloqueio.LIMITE_CURTIDAS_SESSAO, "Limite de curtidas desta sessão atingido."
            )
        }
        curtidasSessao++
        return DecisaoGuardian.Permitido
    }

    /** Sem argumento, zera todos os contadores de falha; com argumento, apenas o da categoria. */
    @Synchronized
    fun registrarSucesso(categoria: CategoriaDeFalha? = null) {
        if (categoria == null || categoria == CategoriaDeFalha.RECONHECIMENTO) falhasDeReconhecimento = 0
        if (categoria == null || categoria == CategoriaDeFalha.ACAO) falhasDeAcao = 0
        if (categoria == null) mudancasInesperadas = 0
    }

    @Synchronized
    fun registrarFalha(categoria: CategoriaDeFalha = CategoriaDeFalha.RECONHECIMENTO): DecisaoGuardian {
        sincronizarDia()
        preCondicoes(relogio.agoraMs())?.let { return it }
        val acumuladas = when (categoria) {
            CategoriaDeFalha.RECONHECIMENTO -> ++falhasDeReconhecimento
            CategoriaDeFalha.ACAO -> ++falhasDeAcao
        }
        if (acumuladas >= config.maxFalhasConsecutivas) {
            return bloquear(MotivoBloqueio.FALHAS_CONSECUTIVAS, "Falhas consecutivas: operações interrompidas.")
        }
        return DecisaoGuardian.Permitido
    }

    @Synchronized
    fun registrarMudancaInesperadaDeInterface(): DecisaoGuardian {
        sincronizarDia()
        preCondicoes(relogio.agoraMs())?.let { return it }
        mudancasInesperadas++
        if (mudancasInesperadas >= config.maxMudancasInesperadas) {
            return bloquear(MotivoBloqueio.INTERFACE_INESPERADA, "A interface mudou de forma inesperada.")
        }
        return DecisaoGuardian.Permitido
    }

    @Synchronized
    fun registrarNavegacaoSemProgresso(): DecisaoGuardian {
        sincronizarDia()
        preCondicoes(relogio.agoraMs())?.let { return it }
        navegacoesSemProgresso++
        if (navegacoesSemProgresso >= config.maxNavegacoesSemProgresso) {
            return bloquear(MotivoBloqueio.LOOP_DETECTADO, "A navegação não está avançando.")
        }
        return DecisaoGuardian.Permitido
    }

    /** Alerta da plataforma detectado: bloqueia tudo até reinício autorizado e verificado. */
    @Synchronized
    fun registrarRestricao(detalhe: String): DecisaoGuardian {
        sincronizarDia()
        return bloquear(MotivoBloqueio.RESTRICAO_DETECTADA, "Restrição detectada: $detalhe")
    }

    /** Botão de emergência. */
    @Synchronized
    fun acionarEmergencia(): DecisaoGuardian {
        sincronizarDia()
        return bloquear(MotivoBloqueio.EMERGENCIA, "Botão de emergência acionado.")
    }

    @Synchronized
    fun instantaneo(): InstantaneoGuardian {
        sincronizarDia()
        val agora = relogio.agoraMs()
        return InstantaneoGuardian(
            sessaoAtiva = sessaoAtiva,
            publicacoesSessao = publicacoesSessao,
            curtidasSessao = curtidasSessao,
            publicacoesHoje = publicacoesHoje,
            tempoAtivoSessaoMs = tempoAtivoSessao(agora),
            falhasConsecutivas = maxOf(falhasDeReconhecimento, falhasDeAcao),
            bloqueio = bloqueio?.motivo
        )
    }

    // ---- internos (sempre chamados com o monitor da instância já adquirido) ----

    private fun preCondicoes(agora: Long): DecisaoGuardian? {
        bloqueio?.let { return DecisaoGuardian.Bloqueado(it.motivo, it.mensagem) }
        if (!sessaoAtiva) {
            return DecisaoGuardian.Bloqueado(
                MotivoBloqueio.AGUARDANDO_AUTORIZACAO, "Nenhuma sessão ativa. Inicie uma sessão para continuar."
            )
        }
        return verificarTempo(agora)
    }

    private fun verificarTempo(agora: Long): DecisaoGuardian? {
        pausaIniciadaEmMs?.let { inicioPausa ->
            val restante = inicioPausa + config.duracaoPausaMs - agora
            if (restante > 0) return DecisaoGuardian.PausaNecessaria(restante)
            tempoPausadoMs += agora - inicioPausa
            pausaIniciadaEmMs = null
            ultimoDescansoMs = agora
        }
        val ativoSessao = tempoAtivoSessao(agora)
        if (ativoSessao >= config.duracaoMaximaSessaoMs) {
            return bloquear(MotivoBloqueio.LIMITE_DURACAO_SESSAO, "Duração máxima da sessão atingida.")
        }
        if (tempoAtivoHojeMs + ativoSessao >= config.limiteDiarioTempoMs) {
            return bloquear(MotivoBloqueio.LIMITE_DIARIO_TEMPO, "Limite diário de tempo de uso atingido.")
        }
        if (config.duracaoPausaMs > 0 && agora - ultimoDescansoMs >= config.intervaloEntrePausasMs) {
            pausaIniciadaEmMs = agora
            return DecisaoGuardian.PausaNecessaria(config.duracaoPausaMs)
        }
        if (config.duracaoPausaMs == 0L && agora - ultimoDescansoMs >= config.intervaloEntrePausasMs) {
            ultimoDescansoMs = agora
        }
        return null
    }

    private fun tempoAtivoSessao(agora: Long): Long {
        if (!sessaoAtiva) return 0L
        val emPausa = pausaIniciadaEmMs?.let { agora - it } ?: 0L
        return (agora - inicioSessaoMs - tempoPausadoMs - emPausa).coerceAtLeast(0L)
    }

    private fun finalizarSessao(agora: Long) {
        if (!sessaoAtiva) return
        tempoAtivoHojeMs += tempoAtivoSessao(agora)
        sessaoAtiva = false
        pausaIniciadaEmMs = null
    }

    private fun bloquear(motivo: MotivoBloqueio, mensagem: String): DecisaoGuardian.Bloqueado {
        finalizarSessao(relogio.agoraMs())
        bloqueio = Bloqueio(motivo, mensagem)
        return DecisaoGuardian.Bloqueado(motivo, mensagem)
    }

    private fun sincronizarDia() {
        val hoje = relogio.diaLocal()
        if (hoje != diaAtual) {
            diaAtual = hoje
            publicacoesHoje = 0
            tempoAtivoHojeMs = 0L
        }
    }

    private fun Bloqueado(motivo: MotivoBloqueio, mensagem: String) = DecisaoGuardian.Bloqueado(motivo, mensagem)

    private companion object {
        /** Quantidade de publicações recentes observadas para detectar vai-e-volta entre poucas publicações. */
        const val JANELA_LOOP = 12
    }
}
