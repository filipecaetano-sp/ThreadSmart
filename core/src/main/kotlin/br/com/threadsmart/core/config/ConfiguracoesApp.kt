package br.com.threadsmart.core.config

import br.com.threadsmart.core.inteligencia.PerfilInteresses

/** Modos de funcionamento do assistente. */
enum class ModoDeFuncionamento {
    /** Apenas analisa e informa. Nenhuma interação (curtir, rolar, atualizar) é permitida. */
    OBSERVADOR,

    /** Sugere curtidas apenas para publicações com relevância suficiente. */
    INTELIGENTE,

    /** Apresenta uma publicação por vez para o usuário decidir. */
    REVISAO_RAPIDA,

    /** Igual ao inteligente, com filtros, quantidade e duração definidos pelo usuário. */
    PERSONALIZADO,

    /** Feed simulado interno. Usa o mesmo fluxo da revisão rápida, com dados marcados como laboratório. */
    LABORATORIO
}

data class ConfiguracaoSessao(
    val modo: ModoDeFuncionamento = ModoDeFuncionamento.INTELIGENTE,
    /** Relevância mínima (0 a 100) para o modo inteligente e o personalizado sugerirem uma curtida. */
    val relevanciaMinima: Int = 40
) {
    init {
        require(relevanciaMinima in 0..100) { "A relevância mínima deve estar entre 0 e 100." }
    }
}

enum class TemaDoApp { SISTEMA, ESCURO, CLARO }

enum class IntensidadeDeAnimacao { DESLIGADA, REDUZIDA, NORMAL }

enum class IdiomaDoApp { SISTEMA, PORTUGUES, INGLES }

enum class TamanhoDoPainel { PEQUENO, MEDIO, GRANDE }

/** Todas as configurações persistidas do aplicativo, num único lugar. */
data class ConfiguracoesApp(
    val sessao: ConfiguracaoSessao = ConfiguracaoSessao(),
    val guardian: ConfiguracaoGuardian = ConfiguracaoGuardian(),
    val reconhecimento: ConfiguracaoReconhecimento = ConfiguracaoReconhecimento(),
    val perfil: PerfilInteresses = PerfilInteresses(),
    val tema: TemaDoApp = TemaDoApp.SISTEMA,
    val intensidadeDasAnimacoes: IntensidadeDeAnimacao = IntensidadeDeAnimacao.NORMAL,
    val vibracao: Boolean = true,
    val notificacoes: Boolean = true,
    val idioma: IdiomaDoApp = IdiomaDoApp.SISTEMA,
    val tamanhoDoPainel: TamanhoDoPainel = TamanhoDoPainel.MEDIO,
    val modoEconomico: Boolean = false,
    val modoDiagnostico: Boolean = false,
    val frequenciaDaAnaliseVisualMs: Long = 1_000L,
    /** Desligado por padrão: o aplicativo só orienta e quem toca no coração é o usuário. */
    val toqueAssistido: Boolean = false,
    /** Desligado por padrão: o aplicativo só orienta e quem rola a tela é o usuário. */
    val navegacaoAssistida: Boolean = false
) {
    init {
        require(frequenciaDaAnaliseVisualMs >= FREQUENCIA_MINIMA_MS) {
            "A análise visual não pode ser mais frequente que a cada $FREQUENCIA_MINIMA_MS ms."
        }
    }

    companion object {
        const val FREQUENCIA_MINIMA_MS = 250L
    }
}
