package br.com.threadsmart.core.protecao

import br.com.threadsmart.core.util.Texto

enum class TipoAlerta {
    TENTE_NOVAMENTE_MAIS_TARDE,
    ACAO_BLOQUEADA,
    ATIVIDADE_SUSPEITA,
    COMPORTAMENTO_AUTOMATIZADO,
    CONTA_RESTRITA,
    CONTA_SUSPENSA,
    LIMITE_DE_REQUISICOES,
    CAPTCHA,
    VERIFICACAO_DE_IDENTIDADE
}

/** De onde veio o texto analisado. Conteúdo de publicações de terceiros nunca dispara alertas. */
enum class OrigemTexto {
    /** Diálogos, avisos, banners e telas do sistema do aplicativo. */
    DIALOGO_OU_AVISO,

    /** Texto escrito por usuários nas publicações. */
    CONTEUDO_DE_PUBLICACAO
}

data class AlertaDetectado(val tipo: TipoAlerta, val trecho: String)

data class ResultadoRestricao(val alertas: List<AlertaDetectado>) {
    val detectada: Boolean get() = alertas.isNotEmpty()

    fun descricao(): String = alertas.joinToString("; ") { "${it.tipo} (\"${it.trecho}\")" }
}

/**
 * Detecta avisos de restrição em português e inglês. A comparação ignora acentos,
 * maiúsculas e pontuação. A camada de acessibilidade deve enviar aqui apenas textos
 * de diálogos e avisos, nunca o conteúdo de publicações.
 */
class DetectorRestricoes {

    private val padroes: List<Pair<TipoAlerta, List<String>>> = listOf(
        TipoAlerta.TENTE_NOVAMENTE_MAIS_TARDE to listOf(
            "tente novamente mais tarde", "tente de novo mais tarde", "try again later"
        ),
        TipoAlerta.ACAO_BLOQUEADA to listOf(
            "acao bloqueada", "esta acao foi bloqueada", "temporariamente bloqueado",
            "temporariamente impedido", "action blocked", "temporarily blocked"
        ),
        TipoAlerta.ATIVIDADE_SUSPEITA to listOf(
            "atividade suspeita", "atividade incomum", "suspicious activity", "unusual activity"
        ),
        TipoAlerta.COMPORTAMENTO_AUTOMATIZADO to listOf(
            "comportamento automatizado", "comportamento automatico", "automated behavior", "automated behaviour"
        ),
        TipoAlerta.CONTA_RESTRITA to listOf(
            "conta restrita", "conta foi restringida", "account restricted",
            "account has been restricted", "restricted account"
        ),
        TipoAlerta.CONTA_SUSPENSA to listOf(
            "conta suspensa", "conta foi suspensa", "conta desativada",
            "account suspended", "has been suspended", "account disabled"
        ),
        TipoAlerta.LIMITE_DE_REQUISICOES to listOf(
            "rate limit", "too many requests", "muitas solicitacoes", "muitas requisicoes", "limite de taxa"
        ),
        TipoAlerta.CAPTCHA to listOf(
            "captcha", "recaptcha", "nao sou um robo", "prove que voce nao e um robo",
            "confirm you are not a robot", "i m not a robot"
        ),
        TipoAlerta.VERIFICACAO_DE_IDENTIDADE to listOf(
            "verifique sua identidade", "confirme sua identidade", "verificacao de identidade",
            "confirme que e voce", "verify your identity", "confirm your identity",
            "identity verification", "confirm that it s you"
        )
    ).map { (tipo, frases) -> tipo to frases.map { Texto.normalizar(it) } }

    fun analisar(
        textos: List<String>,
        origem: OrigemTexto = OrigemTexto.DIALOGO_OU_AVISO
    ): ResultadoRestricao {
        if (origem == OrigemTexto.CONTEUDO_DE_PUBLICACAO) return ResultadoRestricao(emptyList())
        val encontrados = LinkedHashMap<TipoAlerta, AlertaDetectado>()
        for (texto in textos) {
            val normalizado = Texto.normalizar(texto)
            if (normalizado.isEmpty()) continue
            for ((tipo, frases) in padroes) {
                if (tipo in encontrados) continue
                val frase = frases.firstOrNull { Texto.contemFrase(normalizado, it) } ?: continue
                encontrados[tipo] = AlertaDetectado(tipo, frase)
            }
        }
        return ResultadoRestricao(encontrados.values.toList())
    }
}
