package br.com.threadsmart.core.reconhecimento

import br.com.threadsmart.core.config.ConfiguracaoReconhecimento
import br.com.threadsmart.core.modelo.ClassificacaoCurtida
import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.modelo.FonteEvidencia

/**
 * Funde as evidências das três camadas (semântica, visual e modelo) em uma única classificação.
 *
 * Regras de segurança:
 * - evidências conflitantes resultam em estado incerto;
 * - confiança abaixo do mínimo resulta em estado incerto;
 * - "não curtida" nunca é aceita com base em uma única fonte puramente visual ou de modelo;
 * - publicações repetidas e elementos indisponíveis nunca geram pedido de confirmação.
 */
class ClassificadorCurtida(
    private val config: ConfiguracaoReconhecimento = ConfiguracaoReconhecimento()
) {

    fun classificar(
        evidencias: List<EvidenciaCurtida>,
        publicacaoRepetida: Boolean = false
    ): ClassificacaoCurtida {
        if (publicacaoRepetida) {
            return ClassificacaoCurtida(
                EstadoCurtida.REPETIDA, Confianca.MAXIMA, false, "Publicação já analisada nesta sessão."
            )
        }

        val utilizaveis = evidencias.filter { it.estado != EstadoCurtida.DESCONHECIDO }
        if (utilizaveis.isEmpty()) {
            return incerta(Confianca.ZERO, "Nenhuma evidência utilizável.")
        }

        val indisponivel = pontuar(utilizaveis, EstadoCurtida.INDISPONIVEL)
        if (indisponivel >= config.confiancaMinima) {
            return ClassificacaoCurtida(
                EstadoCurtida.INDISPONIVEL, indisponivel, false, "Botão de curtida indisponível."
            )
        }

        val naoCurtida = pontuar(utilizaveis, EstadoCurtida.NAO_CURTIDA)
        val jaCurtida = pontuar(utilizaveis, EstadoCurtida.JA_CURTIDA)
        val melhor = maxOf(naoCurtida, jaCurtida)
        val pior = minOf(naoCurtida, jaCurtida)

        if (pior >= config.limiarConflito) {
            return incerta(melhor, "Evidências conflitantes entre as camadas de reconhecimento.")
        }
        if (melhor < config.confiancaMinima) {
            return incerta(melhor, "Confiança abaixo do mínimo configurado.")
        }

        val estado = if (naoCurtida >= jaCurtida) EstadoCurtida.NAO_CURTIDA else EstadoCurtida.JA_CURTIDA
        if (estado == EstadoCurtida.NAO_CURTIDA) {
            val fontes = utilizaveis.filter { it.estado == estado }.map { it.fonte }.toSet()
            val corroborada = FonteEvidencia.SEMANTICA in fontes || fontes.size >= 2
            if (!corroborada) {
                return incerta(melhor, "Hipótese exclusivamente visual; é necessária corroboração.")
            }
        }
        return ClassificacaoCurtida(estado, melhor, false, "Classificação consistente entre as evidências.")
    }

    /**
     * Combina as evidências de um mesmo estado: considera apenas a melhor evidência de cada fonte
     * (para que repetições não inflem a confiança) e agrega as fontes pela regra "ou probabilístico".
     */
    private fun pontuar(evidencias: List<EvidenciaCurtida>, estado: EstadoCurtida): Confianca {
        val melhorPorFonte = evidencias
            .filter { it.estado == estado }
            .groupBy { it.fonte }
            .mapValues { (fonte, lista) -> fonte.peso * lista.maxOf { it.confianca.percentual } / 100.0 }
        if (melhorPorFonte.isEmpty()) return Confianca.ZERO
        val probabilidadeDeErro = melhorPorFonte.values.fold(1.0) { acumulado, p -> acumulado * (1.0 - p) }
        return Confianca.deFracao(1.0 - probabilidadeDeErro)
    }

    private fun incerta(confianca: Confianca, motivo: String) =
        ClassificacaoCurtida(EstadoCurtida.DESCONHECIDO, confianca, true, motivo)
}
