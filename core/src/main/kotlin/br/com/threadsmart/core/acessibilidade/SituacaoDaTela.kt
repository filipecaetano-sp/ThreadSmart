package br.com.threadsmart.core.acessibilidade

import br.com.threadsmart.core.util.Texto

enum class SituacaoDaTela { NORMAL, CARREGANDO, SEM_CONEXAO }

/**
 * Reconhece carregamento e ausência de conexão a partir de textos fora das publicações e de
 * indicadores de progresso. Um indicador de progresso dentro de uma publicação (por exemplo, um
 * vídeo carregando) também conta; o efeito é apenas adiar a análise.
 */
class DetectorDeSituacaoDaTela {
    private val frasesSemConexao = listOf(
        "sem conexao", "sem conexao com a internet", "voce esta offline", "nao foi possivel conectar",
        "verifique sua conexao", "no internet connection", "you re offline", "couldn t connect",
        "check your connection", "check your internet connection"
    ).map { Texto.normalizar(it) }

    private val frasesCarregando = listOf("carregando", "loading").map { Texto.normalizar(it) }

    fun analisar(raiz: NoDeInterface, textosForaDasPublicacoes: List<String>): SituacaoDaTela {
        val normalizados = textosForaDasPublicacoes.map { Texto.normalizar(it) }
        if (normalizados.any { texto -> frasesSemConexao.any { Texto.contemFrase(texto, it) } }) {
            return SituacaoDaTela.SEM_CONEXAO
        }
        var indicadorDeProgresso = false
        raiz.percorrer { if (it.classe?.contains("ProgressBar") == true) indicadorDeProgresso = true }
        if (indicadorDeProgresso) return SituacaoDaTela.CARREGANDO
        if (normalizados.any { texto -> frasesCarregando.any { Texto.contemFrase(texto, it) } }) {
            return SituacaoDaTela.CARREGANDO
        }
        return SituacaoDaTela.NORMAL
    }
}
