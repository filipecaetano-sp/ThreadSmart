package br.com.threadsmart.core.acessibilidade

import kotlin.math.max
import kotlin.math.min

data class RetanguloDeTela(val esquerda: Int, val topo: Int, val direita: Int, val base: Int) {
    val largura: Int get() = (direita - esquerda).coerceAtLeast(0)
    val altura: Int get() = (base - topo).coerceAtLeast(0)
    val centroX: Int get() = (esquerda + direita) / 2
    val centroY: Int get() = (topo + base) / 2

    /** Fração (0 a 1) da área deste retângulo que está dentro de [tela]. Retângulos vazios retornam 0. */
    fun fracaoVisivelEm(tela: RetanguloDeTela): Double {
        val area = largura.toLong() * altura
        if (area == 0L) return 0.0
        val l = max(esquerda, tela.esquerda)
        val t = max(topo, tela.topo)
        val r = min(direita, tela.direita)
        val b = min(base, tela.base)
        if (r <= l || b <= t) return 0.0
        return ((r - l).toLong() * (b - t)).toDouble() / area
    }
}

/**
 * Cópia independente de plataforma de um nó da árvore de acessibilidade. A camada Android converte
 * os nós reais para este formato; toda a heurística de reconhecimento fica aqui, onde é testável.
 */
data class NoDeInterface(
    val pacote: String? = null,
    val classe: String? = null,
    val idRecurso: String? = null,
    val texto: String? = null,
    val descricao: String? = null,
    val retangulo: RetanguloDeTela = RetanguloDeTela(0, 0, 0, 0),
    val clicavel: Boolean = false,
    val habilitado: Boolean = true,
    val selecionado: Boolean = false,
    val marcado: Boolean = false,
    val ehCampoDeSenha: Boolean = false,
    val filhos: List<NoDeInterface> = emptyList(),
    val visivelAoUsuario: Boolean = true
) {
    /** Percorre este nó e todos os descendentes, em profundidade. */
    fun percorrer(acao: (NoDeInterface) -> Unit) {
        acao(this)
        filhos.forEach { it.percorrer(acao) }
    }
}
