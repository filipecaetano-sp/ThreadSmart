package br.com.threadsmart.core.modelo

import kotlin.math.roundToInt

/** Pontuação de confiança de 0 a 100%. Valores fora do intervalo são limitados. */
@JvmInline
value class Confianca private constructor(val percentual: Int) : Comparable<Confianca> {

    override fun compareTo(other: Confianca): Int = percentual.compareTo(other.percentual)

    override fun toString(): String = "$percentual%"

    companion object {
        val ZERO = Confianca(0)
        val MAXIMA = Confianca(100)

        fun de(percentual: Int): Confianca = Confianca(percentual.coerceIn(0, 100))

        fun deFracao(fracao: Double): Confianca =
            de((fracao.coerceIn(0.0, 1.0) * 100).roundToInt())
    }
}
