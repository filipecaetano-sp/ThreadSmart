package br.com.threadsmart.core.config

import br.com.threadsmart.core.modelo.Confianca

/** Parâmetros do reconhecimento de curtidas. Centralizados aqui para serem ajustáveis nas configurações. */
data class ConfiguracaoReconhecimento(
    /** Abaixo desta confiança o elemento é tratado como incerto e nenhuma ação é sugerida. */
    val confiancaMinima: Confianca = Confianca.de(80),
    /** Se o estado oposto ao dominante atingir este valor, as evidências são consideradas conflitantes. */
    val limiarConflito: Confianca = Confianca.de(40)
) {
    init {
        require(limiarConflito < confiancaMinima) {
            "O limiar de conflito deve ser menor que a confiança mínima."
        }
    }
}

/**
 * Limites do Account Guardian. Os padrões são conservadores, mas representam apenas
 * limites de revisão: não existe garantia de proteção contra restrições da plataforma.
 */
data class ConfiguracaoGuardian(
    val maxPublicacoesPorSessao: Int = 20,
    val maxCurtidasPorSessao: Int = 10,
    val duracaoMaximaSessaoMs: Long = 15 * 60_000L,
    val intervaloEntrePausasMs: Long = 5 * 60_000L,
    val duracaoPausaMs: Long = 60_000L,
    val limiteDiarioPublicacoes: Int = 200,
    val limiteDiarioTempoMs: Long = 60 * 60_000L,
    val maxFalhasConsecutivas: Int = 3,
    val maxMudancasInesperadas: Int = 2,
    val maxRepeticoesConsecutivas: Int = 3,
    val maxNavegacoesSemProgresso: Int = 3,
    val avisoPercentual: Int = 80
) {
    init {
        require(maxPublicacoesPorSessao > 0) { "Limite de publicações por sessão deve ser positivo." }
        require(maxCurtidasPorSessao >= 0) { "Limite de curtidas por sessão não pode ser negativo." }
        require(duracaoMaximaSessaoMs > 0) { "Duração máxima da sessão deve ser positiva." }
        require(intervaloEntrePausasMs > 0) { "Intervalo entre pausas deve ser positivo." }
        require(duracaoPausaMs >= 0) { "Duração da pausa não pode ser negativa." }
        require(limiteDiarioPublicacoes > 0) { "Limite diário de publicações deve ser positivo." }
        require(limiteDiarioTempoMs > 0) { "Limite diário de tempo deve ser positivo." }
        require(maxFalhasConsecutivas > 0) { "Máximo de falhas consecutivas deve ser positivo." }
        require(maxMudancasInesperadas > 0) { "Máximo de mudanças inesperadas deve ser positivo." }
        require(maxRepeticoesConsecutivas > 0) { "Máximo de repetições consecutivas deve ser positivo." }
        require(maxNavegacoesSemProgresso > 0) { "Máximo de navegações sem progresso deve ser positivo." }
        require(avisoPercentual in 1..100) { "O percentual de aviso deve estar entre 1 e 100." }
    }
}
