package br.com.threadsmart.core.inteligencia

import br.com.threadsmart.core.util.Texto
import java.security.MessageDigest

/**
 * Detecta publicações repetidas por identificador, por impressão digital exata do texto
 * normalizado e por similaridade (Jaccard) de palavras. Mantém memória limitada.
 */
class DetectorDuplicatas(
    private val capacidade: Int = 500,
    private val limiarSimilaridade: Double = 0.85
) {
    private class Entrada(val tokens: Set<String>)

    private val porImpressao = LinkedHashMap<String, Entrada>()
    private val idsVistos = LinkedHashSet<String>()

    init {
        require(capacidade > 0) { "A capacidade deve ser positiva." }
        require(limiarSimilaridade in 0.0..1.0) { "A similaridade deve estar entre 0 e 1." }
    }

    /** Retorna true se a publicação já foi vista; caso contrário, registra-a e retorna false. */
    @Synchronized
    fun registrarEVerificar(id: String?, texto: String): Boolean {
        if (id != null) {
            if (id in idsVistos) return true
            idsVistos.add(id)
            aparar(idsVistos)
        }
        val tokens = Texto.tokens(texto)
        if (tokens.size < TOKENS_MINIMOS) return false

        val impressao = impressaoDigital(tokens.joinToString(" "))
        if (impressao in porImpressao) return true

        val conjunto = tokens.toSet()
        if (conjunto.size >= TOKENS_MINIMOS_SIMILARIDADE) {
            val parecida = porImpressao.values.any { outra ->
                outra.tokens.size >= TOKENS_MINIMOS_SIMILARIDADE && jaccard(conjunto, outra.tokens) >= limiarSimilaridade
            }
            if (parecida) return true
        }
        porImpressao[impressao] = Entrada(conjunto)
        aparar(porImpressao.keys)
        return false
    }

    @Synchronized
    fun limpar() {
        porImpressao.clear()
        idsVistos.clear()
    }

    private fun aparar(colecao: MutableCollection<String>) {
        while (colecao.size > capacidade) {
            val iterador = colecao.iterator()
            iterador.next()
            iterador.remove()
        }
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        val intersecao = a.count { it in b }
        val uniao = a.size + b.size - intersecao
        return if (uniao == 0) 0.0 else intersecao.toDouble() / uniao
    }

    private fun impressaoDigital(normalizado: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(normalizado.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val TOKENS_MINIMOS = 3
        const val TOKENS_MINIMOS_SIMILARIDADE = 6
    }
}
