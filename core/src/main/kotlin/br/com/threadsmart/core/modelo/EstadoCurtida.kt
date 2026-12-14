package br.com.threadsmart.core.modelo

/** Classificação final do estado de curtida de uma publicação. */
enum class EstadoCurtida {
    NAO_CURTIDA,
    JA_CURTIDA,
    DESCONHECIDO,
    INDISPONIVEL,
    REPETIDA
}

/** Origem de uma evidência; o peso reflete o quanto cada camada é confiável por si só. */
enum class FonteEvidencia(val peso: Double) {
    SEMANTICA(1.0),
    VISUAL(0.85),
    MODELO(0.7)
}

/** Uma observação feita por uma das camadas de reconhecimento. */
data class EvidenciaCurtida(
    val fonte: FonteEvidencia,
    val estado: EstadoCurtida,
    val confianca: Confianca
)

/** Resultado da fusão das evidências. Quando [incerto] é verdadeiro, nenhuma ação deve ser sugerida. */
data class ClassificacaoCurtida(
    val estado: EstadoCurtida,
    val confianca: Confianca,
    val incerto: Boolean,
    val motivo: String
) {
    /** Somente publicações comprovadamente não curtidas podem gerar um pedido de confirmação ao usuário. */
    val podeSolicitarConfirmacao: Boolean
        get() = estado == EstadoCurtida.NAO_CURTIDA && !incerto
}
