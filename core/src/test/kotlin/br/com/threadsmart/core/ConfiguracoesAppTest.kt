package br.com.threadsmart.core

import br.com.threadsmart.core.config.CodificadorDePerfil
import br.com.threadsmart.core.config.ConfiguracaoSessao
import br.com.threadsmart.core.config.ConfiguracoesApp
import br.com.threadsmart.core.inteligencia.CategoriaInteresse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConfiguracoesAppTest {

    @Test
    fun valoresPadraoSaoValidos() {
        val c = ConfiguracoesApp()
        assertTrue(c.vibracao)
        assertEquals(1_000L, c.frequenciaDaAnaliseVisualMs)
    }

    @Test
    fun valoresInvalidosSaoRejeitados() {
        assertFailsWith<IllegalArgumentException> { ConfiguracoesApp(frequenciaDaAnaliseVisualMs = 100) }
        assertFailsWith<IllegalArgumentException> { ConfiguracaoSessao(relevanciaMinima = 101) }
        assertFailsWith<IllegalArgumentException> { ConfiguracaoSessao(relevanciaMinima = -1) }
    }

    @Test
    fun categoriaSimplesFazIdaEVolta() {
        val original = CategoriaInteresse("Academia", setOf("treino", "hipertrofia"), prioritaria = true)
        assertEquals(original, CodificadorDePerfil.decodificar(CodificadorDePerfil.codificar(original)))
    }

    @Test
    fun caracteresEspeciaisSaoPreservados() {
        val original = CategoriaInteresse("Fé | Reflexões; e \\ mais", setOf("a|b", "c;d", "e\\f", "ação"), prioritaria = false)
        assertEquals(original, CodificadorDePerfil.decodificar(CodificadorDePerfil.codificar(original)))
    }

    @Test
    fun categoriaSemPalavrasFazIdaEVolta() {
        val original = CategoriaInteresse("Vazia", emptySet())
        assertEquals(original, CodificadorDePerfil.decodificar(CodificadorDePerfil.codificar(original)))
    }

    @Test
    fun linhasCorrompidasRetornamNuloSemQuebrar() {
        assertNull(CodificadorDePerfil.decodificar(""))
        assertNull(CodificadorDePerfil.decodificar("so-um-campo"))
        assertNull(CodificadorDePerfil.decodificar("nome|9|a;b"))
        assertNull(CodificadorDePerfil.decodificar("|0|a;b"))
        assertNull(CodificadorDePerfil.decodificar("a|0|b|c"))
    }
}
