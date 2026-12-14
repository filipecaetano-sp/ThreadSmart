package br.com.threadsmart.core.util

import java.text.Normalizer

/**
 * Utilitários de texto compartilhados pelos módulos de proteção e inteligência.
 * Toda comparação de palavras do projeto passa por aqui para ser insensível a
 * maiúsculas, acentos e pontuação.
 */
object Texto {
    private val marcasDiacriticas = Regex("\\p{Mn}+")
    private val naoAlfanumerico = Regex("[^a-z0-9]+")

    /** Converte para minúsculas, remove acentos e troca qualquer pontuação por um espaço. */
    fun normalizar(texto: String): String {
        val decomposto = Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
        val semAcento = marcasDiacriticas.replace(decomposto, "")
        return naoAlfanumerico.replace(semAcento, " ").trim()
    }

    /** Lista de palavras do texto já normalizado. */
    fun tokens(texto: String): List<String> {
        val normalizado = normalizar(texto)
        return if (normalizado.isEmpty()) emptyList() else normalizado.split(' ')
    }

    /** Verifica se a frase (já normalizada) aparece no texto (já normalizado) respeitando limites de palavra. */
    fun contemFrase(textoNormalizado: String, fraseNormalizada: String): Boolean {
        if (fraseNormalizada.isEmpty()) return false
        return " $textoNormalizado ".contains(" $fraseNormalizada ")
    }
}
