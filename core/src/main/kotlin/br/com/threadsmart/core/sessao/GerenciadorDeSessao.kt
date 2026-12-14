package br.com.threadsmart.core.sessao

import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.armazenamento.RepositorioDeEventos
import br.com.threadsmart.core.armazenamento.TipoEvento
import br.com.threadsmart.core.config.ConfiguracaoSessao
import br.com.threadsmart.core.config.ModoDeFuncionamento
import br.com.threadsmart.core.inteligencia.ClassificadorRelevancia
import br.com.threadsmart.core.inteligencia.MotivoBloqueioConteudo
import br.com.threadsmart.core.inteligencia.PublicacaoAnalisada
import br.com.threadsmart.core.modelo.ClassificacaoCurtida
import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.navegacao.EstadoAssistente
import br.com.threadsmart.core.navegacao.EventoAssistente
import br.com.threadsmart.core.navegacao.MaquinaDeEstados
import br.com.threadsmart.core.navegacao.ResultadoTransicao
import br.com.threadsmart.core.protecao.AccountGuardian
import br.com.threadsmart.core.protecao.CategoriaDeFalha
import br.com.threadsmart.core.protecao.DecisaoGuardian
import br.com.threadsmart.core.protecao.DetectorRestricoes
import br.com.threadsmart.core.protecao.MotivoBloqueio
import br.com.threadsmart.core.protecao.OrigemTexto
import br.com.threadsmart.core.protecao.Relogio
import br.com.threadsmart.core.protecao.RelogioDoSistema
import br.com.threadsmart.core.protecao.ResultadoRestricao
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import java.util.UUID

/** O que a camada de acessibilidade observou de uma publicação visível. */
data class PublicacaoObservada(
    /** Identificador opaco (por exemplo, um hash) calculado pela camada de acessibilidade. */
    val id: String,
    val texto: String,
    val evidenciasCurtida: List<EvidenciaCurtida>,
    val ehAnuncio: Boolean = false,
    val idiomaDeclarado: String? = null
)

sealed interface ResultadoDaAnalise {
    /** Publicação certamente não curtida e relevante: aguardando a decisão do usuário. */
    data class SugestaoDeCurtida(
        val idPublicacao: String,
        val relevancia: Int,
        val confianca: Confianca,
        val categorias: List<String>
    ) : ResultadoDaAnalise

    /** Publicação detectada sem pedido de confirmação (modo observador ou relevância baixa). */
    data class Informativa(
        val idPublicacao: String,
        val classificacao: ClassificacaoCurtida,
        val relevancia: Int,
        val motivo: String
    ) : ResultadoDaAnalise

    data class JaCurtida(val idPublicacao: String, val confianca: Confianca) : ResultadoDaAnalise
    data class Indisponivel(val idPublicacao: String) : ResultadoDaAnalise
    data class Incerta(val idPublicacao: String, val motivo: String) : ResultadoDaAnalise
    data class Ignorada(val idPublicacao: String, val motivo: MotivoBloqueioConteudo) : ResultadoDaAnalise
    data class PausaObrigatoria(val restanteMs: Long) : ResultadoDaAnalise
    data class Interrompida(val motivo: MotivoBloqueio, val mensagem: String) : ResultadoDaAnalise
    data class Recusada(val motivo: String) : ResultadoDaAnalise
}

sealed interface ResultadoConfirmacao {
    /** Somente agora a camada de acessibilidade pode executar o toque de curtir. */
    data class LiberarCurtida(val idPublicacao: String) : ResultadoConfirmacao
    data class Recusada(val motivo: String) : ResultadoConfirmacao
    data class PausaObrigatoria(val restanteMs: Long) : ResultadoConfirmacao
    data class Interrompida(val motivo: MotivoBloqueio, val mensagem: String) : ResultadoConfirmacao
}

sealed interface ResultadoComando {
    data object Aceito : ResultadoComando
    data class Recusado(val motivo: String) : ResultadoComando
    data class PausaObrigatoria(val restanteMs: Long) : ResultadoComando
    data class Interrompido(val motivo: MotivoBloqueio, val mensagem: String) : ResultadoComando
}

/**
 * Orquestra uma sessão de revisão: coordena a máquina de estados, o Account Guardian,
 * os classificadores e o registro local de eventos. É a única porta de entrada para as
 * ações do assistente, o que garante que as regras de segurança sejam sempre aplicadas.
 *
 * Todos os métodos são serializados (um por vez). Nenhuma curtida é liberada sem
 * confirmação do usuário, sem nova verificação das evidências e sem aval do Guardian.
 */
class GerenciadorDeSessao(
    private val guardian: AccountGuardian,
    private val maquina: MaquinaDeEstados,
    private val classificadorCurtida: ClassificadorCurtida,
    private val relevancia: ClassificadorRelevancia,
    private val detectorRestricoes: DetectorRestricoes,
    private val repositorio: RepositorioDeEventos,
    private val relogio: Relogio = RelogioDoSistema,
    private val origem: OrigemDados = OrigemDados.REAL,
    private val geradorDeId: () -> String = { UUID.randomUUID().toString() }
) {
    private class PublicacaoAtual(
        val id: String,
        val classificacao: ClassificacaoCurtida,
        val relevancia: Int,
        val categorias: List<String>
    )

    private var configuracao = ConfiguracaoSessao()
    private var sessaoId: String? = null
    private var atual: PublicacaoAtual? = null

    /** Aviso do Guardian da última análise (por exemplo, "perto do limite"). */
    @get:Synchronized
    var avisoAtual: String? = null
        private set

    val estado: EstadoAssistente get() = maquina.estadoAtual

    // ------------------------------------------------------------------ ciclo de vida

    @Synchronized
    fun iniciar(
        config: ConfiguracaoSessao,
        autorizadoPeloUsuario: Boolean,
        contaVerificadaPeloUsuario: Boolean = false
    ): ResultadoComando {
        val estadoAtual = maquina.estadoAtual
        val precisaReiniciar = estadoAtual in ESTADOS_QUE_EXIGEM_REINICIO
        if (precisaReiniciar && !autorizadoPeloUsuario) {
            return ResultadoComando.Recusado("O reinício exige autorização do usuário.")
        }
        if (!precisaReiniciar && estadoAtual != EstadoAssistente.IDLE) {
            return ResultadoComando.Recusado("Já existe uma sessão em andamento.")
        }
        val decisao = guardian.iniciarSessao(autorizadoPeloUsuario, contaVerificadaPeloUsuario)
        if (decisao is DecisaoGuardian.Bloqueado) return ResultadoComando.Recusado(decisao.mensagem)

        if (precisaReiniciar) maquina.processar(EventoAssistente.Reiniciar(autorizadoPeloUsuario = true))
        val inicio = maquina.processar(EventoAssistente.IniciarAnalise)
        if (inicio is ResultadoTransicao.Recusada) {
            guardian.encerrarSessao()
            return ResultadoComando.Recusado(inicio.motivo)
        }
        configuracao = config
        atual = null
        avisoAtual = null
        sessaoId = geradorDeId()
        registrar(TipoEvento.SESSAO_INICIADA, detalhe = config.modo.name)
        return ResultadoComando.Aceito
    }

    /**
     * Reativa o bloqueio de uma restrição detectada em uma execução anterior (por exemplo, se o serviço foi
     * reiniciado). O reinício continua exigindo autorização e a verificação da conta pelo usuário.
     */
    @Synchronized
    fun restaurarRestricaoPendente() {
        guardian.registrarRestricao("Restrição detectada antes do último encerramento do aplicativo.")
        maquina.processar(EventoAssistente.RestricaoDetectada)
    }

    /** Encerramento voluntário do usuário: conta como sessão concluída. */
    @Synchronized
    fun encerrar(): ResultadoComando {
        val resultado = transicionar(EventoAssistente.Encerrar)
        if (resultado is ResultadoComando.Aceito) {
            guardian.encerrarSessao()
            finalizarRegistro(TipoEvento.SESSAO_CONCLUIDA, "ENCERRADA_PELO_USUARIO")
        }
        return resultado
    }

    /** Botão de emergência: interrompe tudo imediatamente. */
    @Synchronized
    fun acionarEmergencia(): ResultadoComando {
        guardian.acionarEmergencia()
        maquina.processar(EventoAssistente.Encerrar)
        finalizarRegistro(TipoEvento.SESSAO_INTERROMPIDA, MotivoBloqueio.EMERGENCIA.name)
        return ResultadoComando.Interrompido(MotivoBloqueio.EMERGENCIA, "Botão de emergência acionado.")
    }

    @Synchronized
    fun pausar(): ResultadoComando = transicionar(EventoAssistente.Pausar)

    @Synchronized
    fun continuar(): ResultadoComando {
        if (maquina.estadoAtual != EstadoAssistente.PAUSED) {
            return ResultadoComando.Recusado("Não há pausa para continuar.")
        }
        val decisao = guardian.verificar()
        if (decisao is DecisaoGuardian.PausaNecessaria) return ResultadoComando.PausaObrigatoria(decisao.restanteMs)
        if (!decisao.liberado) {
            aplicarEfeitosDoBloqueio(decisao)
            return comoComando(decisao)
        }
        return transicionar(EventoAssistente.Continuar)
    }

    /**
     * Saída do Threads, bloqueio de tela ou troca de aplicativo: a navegação é suspensa e as
     * tarefas pendentes são canceladas. Só volta com um "continuar" explícito do usuário.
     */
    @Synchronized
    fun usuarioSaiuDoThreads(motivo: String): ResultadoComando {
        val resultado = transicionar(EventoAssistente.Pausar)
        if (resultado is ResultadoComando.Aceito) {
            atual = null
            registrar(TipoEvento.INTERRUPCAO_EXTERNA, detalhe = motivo)
        }
        return resultado
    }

    // ------------------------------------------------------------------ análise

    @Synchronized
    fun analisarPublicacao(publicacao: PublicacaoObservada): ResultadoDaAnalise {
        val estadoAtual = maquina.estadoAtual
        if (estadoAtual != EstadoAssistente.ANALYZING) {
            return ResultadoDaAnalise.Recusada("Não é possível analisar no estado $estadoAtual.")
        }
        avisoAtual = null
        atual = null

        val decisao = guardian.registrarPublicacaoAnalisada(publicacao.id)
        if (!decisao.liberado) return bloqueioComoAnalise(decisao)
        if (decisao is DecisaoGuardian.PermitidoComAviso) avisoAtual = decisao.mensagem

        val avaliacao = relevancia.avaliar(
            PublicacaoAnalisada(publicacao.id, publicacao.texto, publicacao.ehAnuncio, publicacao.idiomaDeclarado)
        )
        val bloqueioDeConteudo = avaliacao.bloqueio
        if (bloqueioDeConteudo != null) {
            registrar(TipoEvento.PUBLICACAO_ANALISADA, publicacaoId = publicacao.id, detalhe = bloqueioDeConteudo.name)
            val tipo = if (bloqueioDeConteudo == MotivoBloqueioConteudo.REPETIDA) {
                TipoEvento.PUBLICACAO_REPETIDA
            } else {
                TipoEvento.PUBLICACAO_IGNORADA
            }
            registrar(tipo, publicacaoId = publicacao.id, detalhe = bloqueioDeConteudo.name)
            return ResultadoDaAnalise.Ignorada(publicacao.id, bloqueioDeConteudo)
        }

        val classificacao = classificadorCurtida.classificar(publicacao.evidenciasCurtida)
        val categoria = avaliacao.categorias.firstOrNull()
        registrar(
            TipoEvento.PUBLICACAO_ANALISADA,
            publicacaoId = publicacao.id,
            confianca = classificacao.confianca.percentual,
            relevancia = avaliacao.pontuacao,
            categoria = categoria,
            detalhe = classificacao.estado.name
        )

        return when {
            classificacao.incerto || classificacao.estado == EstadoCurtida.DESCONHECIDO -> {
                maquina.processar(EventoAssistente.PublicacaoDetectada)
                atual = PublicacaoAtual(publicacao.id, classificacao, avaliacao.pontuacao, avaliacao.categorias)
                registrar(
                    TipoEvento.ERRO_DE_RECONHECIMENTO, publicacaoId = publicacao.id,
                    confianca = classificacao.confianca.percentual, detalhe = classificacao.motivo
                )
                val falha = guardian.registrarFalha(CategoriaDeFalha.RECONHECIMENTO)
                if (!falha.liberado) {
                    bloqueioComoAnalise(falha)
                } else {
                    ResultadoDaAnalise.Incerta(publicacao.id, classificacao.motivo)
                }
            }
            classificacao.estado == EstadoCurtida.JA_CURTIDA -> {
                guardian.registrarSucesso(CategoriaDeFalha.RECONHECIMENTO)
                maquina.processar(EventoAssistente.PublicacaoJaCurtida)
                atual = PublicacaoAtual(publicacao.id, classificacao, avaliacao.pontuacao, avaliacao.categorias)
                registrar(TipoEvento.JA_CURTIDA, publicacaoId = publicacao.id, confianca = classificacao.confianca.percentual)
                ResultadoDaAnalise.JaCurtida(publicacao.id, classificacao.confianca)
            }
            classificacao.estado == EstadoCurtida.INDISPONIVEL -> {
                guardian.registrarSucesso(CategoriaDeFalha.RECONHECIMENTO)
                maquina.processar(EventoAssistente.PublicacaoDetectada)
                atual = PublicacaoAtual(publicacao.id, classificacao, avaliacao.pontuacao, avaliacao.categorias)
                ResultadoDaAnalise.Indisponivel(publicacao.id)
            }
            else -> analisarNaoCurtida(publicacao.id, classificacao, avaliacao.pontuacao, avaliacao.categorias)
        }
    }

    private fun analisarNaoCurtida(
        id: String,
        classificacao: ClassificacaoCurtida,
        pontuacao: Int,
        categorias: List<String>
    ): ResultadoDaAnalise {
        guardian.registrarSucesso(CategoriaDeFalha.RECONHECIMENTO)
        maquina.processar(EventoAssistente.PublicacaoDetectada)
        atual = PublicacaoAtual(id, classificacao, pontuacao, categorias)

        val deveSugerir = when (configuracao.modo) {
            ModoDeFuncionamento.OBSERVADOR -> false
            ModoDeFuncionamento.REVISAO_RAPIDA, ModoDeFuncionamento.LABORATORIO -> true
            ModoDeFuncionamento.INTELIGENTE, ModoDeFuncionamento.PERSONALIZADO ->
                pontuacao >= configuracao.relevanciaMinima
        }
        if (!deveSugerir) {
            val motivo = if (configuracao.modo == ModoDeFuncionamento.OBSERVADOR) {
                "Modo observador: nenhuma interação é realizada."
            } else {
                "Relevância abaixo do mínimo configurado."
            }
            return ResultadoDaAnalise.Informativa(id, classificacao, pontuacao, motivo)
        }
        maquina.processar(EventoAssistente.ConfirmacaoSolicitada)
        return ResultadoDaAnalise.SugestaoDeCurtida(id, pontuacao, classificacao.confianca, categorias)
    }

    /** "Revisar curtida": o usuário pede para considerar curtir uma publicação que não foi sugerida. */
    @Synchronized
    fun solicitarRevisaoDeCurtida(): ResultadoComando {
        val publicacao = atual
        if (configuracao.modo == ModoDeFuncionamento.OBSERVADOR) {
            return ResultadoComando.Recusado("O modo observador não realiza interações.")
        }
        if (maquina.estadoAtual != EstadoAssistente.POST_DETECTED || publicacao == null) {
            return ResultadoComando.Recusado("Não há publicação disponível para revisão.")
        }
        if (!publicacao.classificacao.podeSolicitarConfirmacao) {
            return ResultadoComando.Recusado("O estado desta publicação não é confiável; a curtida não pode ser sugerida.")
        }
        return transicionar(EventoAssistente.ConfirmacaoSolicitada)
    }

    // ------------------------------------------------------------------ curtida

    /**
     * O usuário confirmou. [evidenciasAtuais] devem ser capturadas NESTE momento: o estado é
     * verificado de novo para impedir curtir (ou descurtir) por engano uma publicação que mudou.
     */
    @Synchronized
    fun confirmarCurtida(idPublicacao: String, evidenciasAtuais: List<EvidenciaCurtida>): ResultadoConfirmacao {
        val publicacao = atual
        if (maquina.estadoAtual != EstadoAssistente.AWAITING_CONFIRMATION || publicacao == null || publicacao.id != idPublicacao) {
            return ResultadoConfirmacao.Recusada("Não há confirmação pendente para esta publicação.")
        }
        val nova = classificadorCurtida.classificar(evidenciasAtuais)
        if (!nova.podeSolicitarConfirmacao) {
            registrar(
                TipoEvento.ERRO_DE_RECONHECIMENTO, publicacaoId = idPublicacao,
                confianca = nova.confianca.percentual, detalhe = "Reverificação antes do toque: ${nova.motivo}"
            )
            maquina.processar(EventoAssistente.UsuarioIgnorou)
            atual = null
            return ResultadoConfirmacao.Recusada(
                "A publicação mudou ou ficou incerta; a curtida foi cancelada por segurança."
            )
        }
        val decisao = guardian.registrarCurtidaConfirmada()
        if (decisao is DecisaoGuardian.Bloqueado && decisao.motivo == MotivoBloqueio.LIMITE_CURTIDAS_SESSAO) {
            return ResultadoConfirmacao.Recusada(decisao.mensagem)
        }
        if (!decisao.liberado) {
            aplicarEfeitosDoBloqueio(decisao)
            return when (decisao) {
                is DecisaoGuardian.PausaNecessaria -> ResultadoConfirmacao.PausaObrigatoria(decisao.restanteMs)
                is DecisaoGuardian.Bloqueado -> ResultadoConfirmacao.Interrompida(decisao.motivo, decisao.mensagem)
                else -> ResultadoConfirmacao.Recusada("Operação não permitida.")
            }
        }
        maquina.processar(EventoAssistente.UsuarioConfirmou)
        registrar(
            TipoEvento.CURTIDA_CONFIRMADA, publicacaoId = idPublicacao, confianca = nova.confianca.percentual,
            relevancia = publicacao.relevancia, categoria = publicacao.categorias.firstOrNull()
        )
        return ResultadoConfirmacao.LiberarCurtida(idPublicacao)
    }

    /** A camada de acessibilidade informa se o toque funcionou. Estado esperado: USER_CONFIRMED. */
    @Synchronized
    fun registrarResultadoDaCurtida(sucesso: Boolean): ResultadoComando {
        if (maquina.estadoAtual != EstadoAssistente.USER_CONFIRMED) {
            return ResultadoComando.Recusado("Nenhuma curtida confirmada aguardando resultado.")
        }
        val idPublicacao = atual?.id
        atual = null
        if (sucesso) {
            guardian.registrarSucesso(CategoriaDeFalha.ACAO)
            return transicionar(EventoAssistente.AcaoConcluida)
        }
        registrar(TipoEvento.FALHA_NA_ACAO, publicacaoId = idPublicacao, detalhe = "O toque de curtir falhou.")
        val falha = guardian.registrarFalha(CategoriaDeFalha.ACAO)
        if (!falha.liberado) {
            aplicarEfeitosDoBloqueio(falha)
            return comoComando(falha)
        }
        return transicionar(EventoAssistente.AcaoConcluida)
    }

    /**
     * O usuário confirmou a curtida, mas não a realizou (por exemplo, o tempo para tocar acabou). Não é uma
     * falha do aplicativo: a sessão volta à análise sem acionar o contador de falhas.
     */
    @Synchronized
    fun desistirDaCurtida(): ResultadoComando {
        if (maquina.estadoAtual != EstadoAssistente.USER_CONFIRMED) {
            return ResultadoComando.Recusado("Nenhuma curtida confirmada aguardando resultado.")
        }
        val idPublicacao = atual?.id
        atual = null
        registrar(TipoEvento.PUBLICACAO_IGNORADA, publicacaoId = idPublicacao, detalhe = "DESISTENCIA_APOS_CONFIRMAR")
        return transicionar(EventoAssistente.AcaoConcluida)
    }

    @Synchronized
    fun ignorar(): ResultadoComando {
        val idPublicacao = atual?.id
        val resultado = transicionar(EventoAssistente.UsuarioIgnorou)
        if (resultado is ResultadoComando.Aceito) {
            registrar(TipoEvento.PUBLICACAO_IGNORADA, publicacaoId = idPublicacao, detalhe = "IGNORADA_PELO_USUARIO")
            atual = null
        }
        return resultado
    }

    // ------------------------------------------------------------------ navegação

    /** Rolar para a próxima publicação ou atualizar o feed. Não é permitido no modo observador. */
    @Synchronized
    fun solicitarNavegacao(): ResultadoComando {
        if (configuracao.modo == ModoDeFuncionamento.OBSERVADOR) {
            return ResultadoComando.Recusado("O modo observador não realiza interações.")
        }
        if (maquina.estadoAtual in ESTADOS_ATIVOS_SEM_SESSAO) {
            return ResultadoComando.Recusado("Não há sessão ativa.")
        }
        val decisao = guardian.verificar()
        if (decisao is DecisaoGuardian.PausaNecessaria) {
            maquina.processar(EventoAssistente.Pausar)
            return ResultadoComando.PausaObrigatoria(decisao.restanteMs)
        }
        if (!decisao.liberado) {
            aplicarEfeitosDoBloqueio(decisao)
            return comoComando(decisao)
        }
        val resultado = transicionar(EventoAssistente.NavegacaoSolicitada)
        if (resultado is ResultadoComando.Aceito) atual = null
        return resultado
    }

    /** [progrediu] é falso quando a rolagem não mudou a tela (fim do feed, travamento ou loop). */
    @Synchronized
    fun navegacaoConcluida(progrediu: Boolean): ResultadoComando {
        val resultado = transicionar(EventoAssistente.NavegacaoConcluida)
        if (resultado !is ResultadoComando.Aceito) return resultado
        if (!progrediu) {
            val decisao = guardian.registrarNavegacaoSemProgresso()
            if (!decisao.liberado) {
                aplicarEfeitosDoBloqueio(decisao)
                return comoComando(decisao)
            }
        }
        return ResultadoComando.Aceito
    }

    @Synchronized
    fun carregamentoIniciado(): ResultadoComando = transicionar(EventoAssistente.CarregamentoIniciado)

    @Synchronized
    fun carregamentoConcluido(): ResultadoComando = transicionar(EventoAssistente.CarregamentoConcluido)

    /** Mudança de tela inesperada (por exemplo, saiu da lista de publicações). */
    @Synchronized
    fun interfaceMudouInesperadamente(): ResultadoComando {
        val decisao = guardian.registrarMudancaInesperadaDeInterface()
        if (!decisao.liberado) {
            aplicarEfeitosDoBloqueio(decisao)
            return comoComando(decisao)
        }
        return ResultadoComando.Aceito
    }

    // ------------------------------------------------------------------ restrições

    /**
     * Recebe textos de diálogos, avisos e telas do sistema (nunca de publicações). Qualquer
     * alerta interrompe tudo, cancela ações pendentes e impede o reinício automático.
     */
    @Synchronized
    fun analisarTextosDeAviso(textos: List<String>): ResultadoRestricao {
        val resultado = detectorRestricoes.analisar(textos, OrigemTexto.DIALOGO_OU_AVISO)
        if (!resultado.detectada) return resultado
        registrar(TipoEvento.ALERTA_DE_RESTRICAO, detalhe = resultado.descricao())
        guardian.registrarRestricao(resultado.descricao())
        maquina.processar(EventoAssistente.RestricaoDetectada)
        atual = null
        finalizarRegistro(TipoEvento.SESSAO_INTERROMPIDA, MotivoBloqueio.RESTRICAO_DETECTADA.name)
        return resultado
    }

    // ------------------------------------------------------------------ internos

    private fun transicionar(evento: EventoAssistente): ResultadoComando =
        when (val resultado = maquina.processar(evento)) {
            is ResultadoTransicao.Aceita -> ResultadoComando.Aceito
            is ResultadoTransicao.Recusada -> ResultadoComando.Recusado(resultado.motivo)
        }

    private fun comoComando(decisao: DecisaoGuardian): ResultadoComando = when (decisao) {
        is DecisaoGuardian.PausaNecessaria -> ResultadoComando.PausaObrigatoria(decisao.restanteMs)
        is DecisaoGuardian.Bloqueado -> ResultadoComando.Interrompido(decisao.motivo, decisao.mensagem)
        else -> ResultadoComando.Aceito
    }

    private fun bloqueioComoAnalise(decisao: DecisaoGuardian): ResultadoDaAnalise {
        aplicarEfeitosDoBloqueio(decisao)
        return when (decisao) {
            is DecisaoGuardian.PausaNecessaria -> ResultadoDaAnalise.PausaObrigatoria(decisao.restanteMs)
            is DecisaoGuardian.Bloqueado -> ResultadoDaAnalise.Interrompida(decisao.motivo, decisao.mensagem)
            else -> ResultadoDaAnalise.Recusada("Operação não permitida.")
        }
    }

    /** Traduz uma decisão do Guardian em transições da máquina de estados e no registro da sessão. */
    private fun aplicarEfeitosDoBloqueio(decisao: DecisaoGuardian) {
        when (decisao) {
            is DecisaoGuardian.PausaNecessaria -> {
                maquina.processar(EventoAssistente.Pausar)
                atual = null
            }
            is DecisaoGuardian.Bloqueado -> {
                val evento: EventoAssistente? = when (decisao.motivo) {
                    MotivoBloqueio.RESTRICAO_DETECTADA -> EventoAssistente.RestricaoDetectada
                    MotivoBloqueio.FALHAS_CONSECUTIVAS,
                    MotivoBloqueio.INTERFACE_INESPERADA,
                    MotivoBloqueio.LOOP_DETECTADO -> EventoAssistente.ErroOcorrido
                    MotivoBloqueio.AGUARDANDO_AUTORIZACAO -> null
                    else -> EventoAssistente.Encerrar
                }
                if (evento != null) maquina.processar(evento)
                atual = null
                val tipo = if (decisao.motivo in MOTIVOS_DE_CONCLUSAO) {
                    TipoEvento.SESSAO_CONCLUIDA
                } else {
                    TipoEvento.SESSAO_INTERROMPIDA
                }
                finalizarRegistro(tipo, decisao.motivo.name)
            }
            else -> Unit
        }
    }

    private fun finalizarRegistro(tipo: TipoEvento, detalhe: String) {
        if (sessaoId == null) return
        registrar(tipo, detalhe = detalhe)
        sessaoId = null
    }

    private fun registrar(
        tipo: TipoEvento,
        publicacaoId: String? = null,
        confianca: Int? = null,
        relevancia: Int? = null,
        categoria: String? = null,
        detalhe: String? = null
    ) {
        repositorio.inserir(
            RegistroEvento(
                tipo = tipo,
                instanteMs = relogio.agoraMs(),
                sessaoId = sessaoId,
                origem = origem,
                publicacaoId = publicacaoId,
                confianca = confianca,
                relevancia = relevancia,
                categoria = categoria,
                detalhe = detalhe
            )
        )
    }

    private companion object {
        val ESTADOS_QUE_EXIGEM_REINICIO = setOf(
            EstadoAssistente.STOPPED, EstadoAssistente.ERROR, EstadoAssistente.RESTRICTION_DETECTED
        )
        val ESTADOS_ATIVOS_SEM_SESSAO = setOf(
            EstadoAssistente.IDLE, EstadoAssistente.STOPPED, EstadoAssistente.ERROR,
            EstadoAssistente.RESTRICTION_DETECTED, EstadoAssistente.PAUSED
        )
        val MOTIVOS_DE_CONCLUSAO = setOf(
            MotivoBloqueio.LIMITE_PUBLICACOES_SESSAO, MotivoBloqueio.LIMITE_DURACAO_SESSAO,
            MotivoBloqueio.LIMITE_DIARIO_PUBLICACOES, MotivoBloqueio.LIMITE_DIARIO_TEMPO
        )
    }
}
