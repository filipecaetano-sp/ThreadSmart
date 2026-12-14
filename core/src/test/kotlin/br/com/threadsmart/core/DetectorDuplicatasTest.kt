package br.com.threadsmart.core

import br.com.threadsmart.core.inteligencia.DetectorDuplicatas
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DetectorDuplicatasTest {

    @Test
    fun mesmoTextoComFormatacaoDiferenteEhRepetido() {
        val d = DetectorDuplicatas()
        assertFalse(d.registrarEVerificar(null, "Hoje o treino foi muito pesado!"))
        assertTrue(d.registrarEVerificar(null, "hoje, o TREINO foi muito pesado"))
    }

    @Test
    fun textosQuaseIguaisSaoRepetidosPorSimilaridade() {
        val d = DetectorDuplicatas()
        val base = "o novo console chegou hoje e o gameplay está incrível com gráficos muito bons"
        assertFalse(d.registrarEVerificar(null, base))
        assertTrue(d.registrarEVerificar(null, "$base demais"))
    }

    @Test
    fun textosDiferentesNaoSaoRepetidos() {
        val d = DetectorDuplicatas()
        assertFalse(d.registrarEVerificar(null, "receita simples de bolo de cenoura com cobertura"))
        assertFalse(d.registrarEVerificar(null, "resultado da rodada de futebol de ontem à noite"))
    }

    @Test
    fun mesmoIdentificadorEhRepetidoMesmoComTextoDiferente() {
        val d = DetectorDuplicatas()
        assertFalse(d.registrarEVerificar("abc", "um texto qualquer aqui"))
        assertTrue(d.registrarEVerificar("abc", "outro texto totalmente diferente"))
    }

    @Test
    fun textosMuitoCurtosNaoSaoComparadosPorTexto() {
        val d = DetectorDuplicatas()
        assertFalse(d.registrarEVerificar(null, "ok"))
        assertFalse(d.registrarEVerificar(null, "ok"))
    }

    @Test
    fun memoriaEhLimitadaEOsMaisAntigosSaoEsquecidos() {
        val d = DetectorDuplicatas(capacidade = 3)
        for (i in 1..4) assertFalse(d.registrarEVerificar(null, "publicacao numero $i com texto unico $i"))
        assertFalse(d.registrarEVerificar(null, "publicacao numero 1 com texto unico 1"))
        assertTrue(d.registrarEVerificar(null, "publicacao numero 4 com texto unico 4"))
    }

    @Test
    fun limparEsqueceTudo() {
        val d = DetectorDuplicatas()
        d.registrarEVerificar("x", "texto de teste simples aqui")
        d.limpar()
        assertFalse(d.registrarEVerificar("x", "texto de teste simples aqui"))
    }

    @Test
    fun parametrosInvalidosSaoRejeitados() {
        assertFailsWith<IllegalArgumentException> { DetectorDuplicatas(capacidade = 0) }
        assertFailsWith<IllegalArgumentException> { DetectorDuplicatas(limiarSimilaridade = 1.5) }
    }
}
