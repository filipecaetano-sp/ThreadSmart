package br.com.threadsmart.core

import br.com.threadsmart.core.inteligencia.CategoriaInteresse
import br.com.threadsmart.core.inteligencia.ClassificadorRelevancia
import br.com.threadsmart.core.inteligencia.MotivoBloqueioConteudo
import br.com.threadsmart.core.inteligencia.PerfilInteresses
import br.com.threadsmart.core.inteligencia.PublicacaoAnalisada
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClassificadorRelevanciaTest {

    private val academia = CategoriaInteresse("Academia", setOf("treino", "hipertrofia", "musculação"))
    private val games = CategoriaInteresse("Games", setOf("gameplay", "console"), prioritaria = true)

    private fun post(texto: String, id: String? = null) = PublicacaoAnalisada(id, texto)

    @Test
    fun publicacaoQueCasaComCategoriaRecebePontuacaoEMotivo() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia)))
        val r = c.avaliar(post("Hoje o treino de hipertrofia foi pesado"))
        assertFalse(r.bloqueada)
        assertEquals(35, r.pontuacao)
        assertEquals(listOf("Academia"), r.categorias)
        assertTrue(r.motivos.isNotEmpty())
    }

    @Test
    fun semCorrespondenciaAPontuacaoEhZero() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia)))
        assertEquals(0, c.avaliar(post("Receita de bolo de cenoura")).pontuacao)
    }

    @Test
    fun categoriaPrioritariaPesaMaisQueAComum() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia, games)))
        val comum = c.avaliar(post("Meu treino de hoje")).pontuacao
        val prioritaria = c.avaliar(post("Meu gameplay de hoje")).pontuacao
        assertTrue(prioritaria > comum)
    }

    @Test
    fun correspondenciaIgnoraAcentosECaixa() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia)))
        assertTrue(c.avaliar(post("MUSCULACAO todo dia")).pontuacao > 0)
    }

    @Test
    fun pontuacaoSempreFicaEntreZeroECem() {
        val enorme = CategoriaInteresse("Tudo", (1..40).map { "palavra$it" }.toSet(), prioritaria = true)
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = List(5) { enorme }))
        val texto = (1..40).joinToString(" ") { "palavra$it" }
        assertEquals(100, c.avaliar(post(texto)).pontuacao)
    }

    @Test
    fun palavraBloqueadaZeraEBloqueia() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia), palavrasBloqueadas = setOf("política")))
        val r = c.avaliar(post("Treino e política no mesmo post"))
        assertEquals(MotivoBloqueioConteudo.PALAVRA_BLOQUEADA, r.bloqueio)
        assertEquals(0, r.pontuacao)
    }

    @Test
    fun filtraAnunciosDeclaradosEPorMarcador() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia)))
        assertEquals(MotivoBloqueioConteudo.ANUNCIO, c.avaliar(PublicacaoAnalisada(null, "Treino", ehAnuncio = true)).bloqueio)
        assertEquals(MotivoBloqueioConteudo.ANUNCIO, c.avaliar(post("Patrocinado: suplemento para treino")).bloqueio)
    }

    @Test
    fun filtraSpam() {
        val c = ClassificadorRelevancia(PerfilInteresses())
        assertEquals(MotivoBloqueioConteudo.SPAM, c.avaliar(post("Ganhe dinheiro rápido agora")).bloqueio)
        assertEquals(MotivoBloqueioConteudo.SPAM, c.avaliar(post("veja http://a.co http://b.co http://c.co")).bloqueio)
        assertEquals(MotivoBloqueioConteudo.SPAM, c.avaliar(post("COMPRE AGORA MESMO ESSA OFERTA IMPERDÍVEL HOJE")).bloqueio)
        assertEquals(MotivoBloqueioConteudo.SPAM, c.avaliar(post("incrível!!!!!! confira")).bloqueio)
    }

    @Test
    fun filtroDeIdiomaBloqueiaApenasQuandoTemCerteza() {
        val c = ClassificadorRelevancia(PerfilInteresses(idiomasPermitidos = setOf("pt")))
        assertEquals(
            MotivoBloqueioConteudo.IDIOMA_NAO_PERMITIDO,
            c.avaliar(post("This is just what you need and that is the point")).bloqueio
        )
        assertNull(c.avaliar(post("Isso não é muito para você, mas foi bom")).bloqueio)
        assertNull(c.avaliar(post("ok")).bloqueio)
        assertEquals(
            MotivoBloqueioConteudo.IDIOMA_NAO_PERMITIDO,
            c.avaliar(PublicacaoAnalisada(null, "qualquer", idiomaDeclarado = "EN")).bloqueio
        )
    }

    @Test
    fun conteudoRepetidoEhBloqueadoPorTextoOuPorId() {
        val c = ClassificadorRelevancia(PerfilInteresses(categorias = listOf(academia)))
        assertFalse(c.avaliar(post("Meu treino de hoje foi muito bom, pesado e longo", "1")).bloqueada)
        assertEquals(MotivoBloqueioConteudo.REPETIDA, c.avaliar(post("Meu treino de hoje foi muito bom, pesado e longo", "2")).bloqueio)
        assertEquals(MotivoBloqueioConteudo.REPETIDA, c.avaliar(post("texto totalmente diferente aqui", "1")).bloqueio)
    }

    @Test
    fun filtroDeRepetidasPodeSerDesligado() {
        val c = ClassificadorRelevancia(PerfilInteresses(bloquearRepetidas = false))
        c.avaliar(post("Meu treino de hoje foi muito bom, pesado e longo"))
        assertFalse(c.avaliar(post("Meu treino de hoje foi muito bom, pesado e longo")).bloqueada)
    }

    @Test
    fun palavrasDesejadasSomamPontos() {
        val c = ClassificadorRelevancia(PerfilInteresses(palavrasDesejadas = setOf("kotlin", "android")))
        assertEquals(20, c.avaliar(post("Kotlin para Android é ótimo")).pontuacao)
    }

    @Test
    fun feedbackPositivoEPositivoAumentamENegativoDiminui() {
        val perfil = PerfilInteresses(palavrasDesejadas = setOf("energia"))
        val c = ClassificadorRelevancia(perfil)
        val texto = "energia renovável solar"
        val base = c.avaliar(post(texto)).pontuacao
        c.registrarFeedback(texto, util = true)
        c.registrarFeedback(texto, util = true)
        val depoisPositivo = c.avaliar(post("$texto novamente")).pontuacao
        assertTrue(depoisPositivo > base)
        repeat(6) { c.registrarFeedback(texto, util = false) }
        val depoisNegativo = c.avaliar(post("$texto outra vez")).pontuacao
        assertTrue(depoisNegativo < base)
    }

    @Test
    fun ajustesPodemSerExportadosImportadosEApagados() {
        val c = ClassificadorRelevancia()
        c.registrarFeedback("energia renovável solar", util = true)
        val salvos = c.exportarAjustes()
        assertTrue(salvos.isNotEmpty())
        val outro = ClassificadorRelevancia()
        outro.importarAjustes(salvos)
        assertEquals(salvos, outro.exportarAjustes())
        outro.apagarAjustes()
        assertTrue(outro.exportarAjustes().isEmpty())
    }

    @Test
    fun ajusteAprendidoTemLimite() {
        val c = ClassificadorRelevancia()
        repeat(100) { c.registrarFeedback("alpha bravo charlie delta echoo foxtrot golf hotel india", util = true) }
        assertTrue(c.avaliar(post("alpha bravo charlie delta echoo foxtrot golf hotel india")).pontuacao <= 20)
    }
}
