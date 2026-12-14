package br.com.threadsmart.core.inteligencia

import br.com.threadsmart.core.util.Texto

data class CategoriaInteresse(
    val nome: String,
    val palavrasChave: Set<String>,
    val prioritaria: Boolean = false
)

data class PerfilInteresses(
    val categorias: List<CategoriaInteresse> = emptyList(),
    val palavrasDesejadas: Set<String> = emptySet(),
    val palavrasBloqueadas: Set<String> = emptySet(),
    /** Códigos "pt", "en" ou "es". Vazio significa todos os idiomas. */
    val idiomasPermitidos: Set<String> = emptySet(),
    val bloquearAnuncios: Boolean = true,
    val bloquearSpam: Boolean = true,
    val bloquearRepetidas: Boolean = true
)

data class PublicacaoAnalisada(
    val id: String?,
    val texto: String,
    val ehAnuncio: Boolean = false,
    val idiomaDeclarado: String? = null
)

enum class MotivoBloqueioConteudo {
    PALAVRA_BLOQUEADA,
    ANUNCIO,
    SPAM,
    IDIOMA_NAO_PERMITIDO,
    REPETIDA
}

data class AvaliacaoRelevancia(
    val pontuacao: Int,
    val bloqueio: MotivoBloqueioConteudo?,
    val categorias: List<String>,
    val motivos: List<String>
) {
    val bloqueada: Boolean get() = bloqueio != null
}

/**
 * Classificador local de relevância (0 a 100). Tudo roda no aparelho; o aprendizado por
 * feedback é uma tabela simples de ajustes por palavra, que pode ser exportada e importada
 * para persistência local.
 */
class ClassificadorRelevancia(
    private val perfil: PerfilInteresses = PerfilInteresses(),
    private val duplicatas: DetectorDuplicatas = DetectorDuplicatas()
) {
    private class CategoriaNormalizada(val nome: String, val prioritaria: Boolean, val palavras: Set<String>)

    private val categorias = perfil.categorias.map { categoria ->
        CategoriaNormalizada(
            categoria.nome,
            categoria.prioritaria,
            categoria.palavrasChave.map { Texto.normalizar(it) }.filter { it.isNotEmpty() }.toSet()
        )
    }
    private val desejadas = perfil.palavrasDesejadas.map { Texto.normalizar(it) }.filter { it.isNotEmpty() }.toSet()
    private val bloqueadas = perfil.palavrasBloqueadas.map { Texto.normalizar(it) }.filter { it.isNotEmpty() }.toSet()
    private val ajustes = HashMap<String, Int>()

    @Synchronized
    fun avaliar(publicacao: PublicacaoAnalisada): AvaliacaoRelevancia {
        val normalizado = Texto.normalizar(publicacao.texto)
        // O registro de duplicatas acontece sempre, para que a próxima ocorrência seja reconhecida.
        val repetida = duplicatas.registrarEVerificar(publicacao.id, publicacao.texto)

        if (perfil.bloquearAnuncios && (publicacao.ehAnuncio || marcadoresDeAnuncio.any { Texto.contemFrase(normalizado, it) })) {
            return bloqueada(MotivoBloqueioConteudo.ANUNCIO, "Anúncio ou conteúdo patrocinado.")
        }
        if (bloqueadas.any { Texto.contemFrase(normalizado, it) }) {
            return bloqueada(MotivoBloqueioConteudo.PALAVRA_BLOQUEADA, "Contém palavra bloqueada.")
        }
        if (perfil.bloquearSpam && pareceSpam(publicacao.texto, normalizado)) {
            return bloqueada(MotivoBloqueioConteudo.SPAM, "Padrão típico de spam.")
        }
        if (perfil.idiomasPermitidos.isNotEmpty()) {
            val idioma = publicacao.idiomaDeclarado?.lowercase() ?: detectarIdioma(normalizado)
            if (idioma != null && idioma !in perfil.idiomasPermitidos) {
                return bloqueada(MotivoBloqueioConteudo.IDIOMA_NAO_PERMITIDO, "Idioma não permitido: $idioma.")
            }
        }
        if (perfil.bloquearRepetidas && repetida) {
            return bloqueada(MotivoBloqueioConteudo.REPETIDA, "Conteúdo repetido.")
        }

        val motivos = mutableListOf<String>()
        val correspondentes = mutableListOf<String>()
        var pontos = 0.0

        for (categoria in categorias) {
            val acertos = categoria.palavras.count { Texto.contemFrase(normalizado, it) }
            if (acertos == 0) continue
            var parcial = minOf(50.0, 25.0 + 10.0 * (acertos - 1))
            if (categoria.prioritaria) parcial *= 1.5
            pontos += parcial
            correspondentes.add(categoria.nome)
            motivos.add("Categoria \"${categoria.nome}\": $acertos palavra(s)-chave.")
        }
        val acertosDesejadas = desejadas.count { Texto.contemFrase(normalizado, it) }
        if (acertosDesejadas > 0) {
            pontos += minOf(30, acertosDesejadas * 10)
            motivos.add("$acertosDesejadas palavra(s) desejada(s).")
        }
        val ajuste = ajusteAprendido(publicacao.texto)
        if (ajuste != 0) {
            pontos += ajuste
            motivos.add("Ajuste aprendido pelo seu feedback: $ajuste.")
        }

        return AvaliacaoRelevancia(pontos.toInt().coerceIn(0, 100), null, correspondentes, motivos)
    }

    /** Registra se uma sugestão foi útil; afeta as próximas avaliações de textos com as mesmas palavras. */
    @Synchronized
    fun registrarFeedback(texto: String, util: Boolean) {
        val delta = if (util) PASSO_FEEDBACK else -PASSO_FEEDBACK
        for (token in tokensRelevantes(texto)) {
            ajustes[token] = ((ajustes[token] ?: 0) + delta).coerceIn(-LIMITE_POR_PALAVRA, LIMITE_POR_PALAVRA)
        }
        if (ajustes.size > MAX_AJUSTES) {
            val descartar = ajustes.entries
                .sortedBy { kotlin.math.abs(it.value) }
                .take(ajustes.size - MAX_AJUSTES_APOS_LIMPEZA)
                .map { it.key }
            descartar.forEach { ajustes.remove(it) }
        }
    }

    @Synchronized
    fun exportarAjustes(): Map<String, Int> = ajustes.toMap()

    @Synchronized
    fun importarAjustes(salvos: Map<String, Int>) {
        ajustes.clear()
        salvos.forEach { (palavra, valor) -> ajustes[palavra] = valor.coerceIn(-LIMITE_POR_PALAVRA, LIMITE_POR_PALAVRA) }
    }

    @Synchronized
    fun apagarAjustes() {
        ajustes.clear()
    }

    private fun ajusteAprendido(texto: String): Int =
        tokensRelevantes(texto).sumOf { ajustes[it] ?: 0 }.coerceIn(-LIMITE_TOTAL_AJUSTE, LIMITE_TOTAL_AJUSTE)

    private fun tokensRelevantes(texto: String): Set<String> =
        Texto.tokens(texto).filter { it.length >= 4 && it !in palavrasVazias }.toSet()

    private fun bloqueada(motivo: MotivoBloqueioConteudo, descricao: String) =
        AvaliacaoRelevancia(0, motivo, emptyList(), listOf(descricao))

    private fun pareceSpam(original: String, normalizado: String): Boolean {
        if (regexLink.findAll(original).count() >= 3) return true
        if (regexHashtag.findAll(original).count() >= 8) return true
        if (regexPontuacaoRepetida.containsMatchIn(original)) return true
        val letras = original.filter { it.isLetter() }
        if (letras.length >= 20 && letras.count { it.isUpperCase() }.toDouble() / letras.length > 0.7) return true
        return frasesDeSpam.any { Texto.contemFrase(normalizado, it) }
    }

    companion object {
        private const val PASSO_FEEDBACK = 2
        private const val LIMITE_POR_PALAVRA = 10
        private const val LIMITE_TOTAL_AJUSTE = 20
        private const val MAX_AJUSTES = 2000
        private const val MAX_AJUSTES_APOS_LIMPEZA = 1500

        private val regexLink = Regex("https?://\\S+|www\\.\\S+")
        private val regexHashtag = Regex("#\\p{L}[\\p{L}\\p{N}_]*")
        private val regexPontuacaoRepetida = Regex("([!?$])\\1{4,}")

        private val marcadoresDeAnuncio = listOf(
            "patrocinado", "sponsored", "publicidade", "anuncio", "promoted", "paid partnership", "parceria paga", "publi"
        )

        private val frasesDeSpam = listOf(
            "ganhe dinheiro rapido", "renda extra garantida", "clique no link da bio", "follow for follow",
            "siga de volta", "sigo de volta", "dm for promo", "make money fast", "click the link in bio"
        ).map { Texto.normalizar(it) }

        private val palavrasPt = setOf(
            "nao", "uma", "voce", "isso", "muito", "tem", "para", "com", "mais", "como", "mas", "foi",
            "sao", "dos", "das", "pra", "esta"
        )
        private val palavrasEn = setOf(
            "the", "and", "that", "with", "this", "have", "you", "not", "are", "was", "but", "from",
            "they", "what", "just", "about"
        )
        private val palavrasEs = setOf(
            "los", "las", "una", "pero", "muy", "del", "este", "porque", "tambien", "estoy", "hoy", "usted", "cuando"
        )
        private val palavrasVazias = palavrasPt + palavrasEn + palavrasEs

        /** Detecção simples por palavras funcionais; retorna null quando não há evidência suficiente. */
        fun detectarIdioma(textoNormalizado: String): String? {
            val tokens = textoNormalizado.split(' ').filter { it.isNotEmpty() }
            val pontuacao = mapOf(
                "pt" to tokens.count { it in palavrasPt },
                "en" to tokens.count { it in palavrasEn },
                "es" to tokens.count { it in palavrasEs }
            )
            val melhor = pontuacao.maxByOrNull { it.value } ?: return null
            val empatados = pontuacao.count { it.value == melhor.value }
            return if (melhor.value >= 2 && empatados == 1) melhor.key else null
        }
    }
}
