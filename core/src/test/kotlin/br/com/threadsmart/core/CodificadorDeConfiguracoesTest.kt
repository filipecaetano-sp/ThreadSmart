package br.com.threadsmart.core

import br.com.threadsmart.core.config.CodificadorDeConfiguracoes
import br.com.threadsmart.core.config.ConfiguracaoGuardian
import br.com.threadsmart.core.config.ConfiguracaoReconhecimento
import br.com.threadsmart.core.config.ConfiguracaoSessao
import br.com.threadsmart.core.config.ConfiguracoesApp
import br.com.threadsmart.core.config.IdiomaDoApp
import br.com.threadsmart.core.config.IntensidadeDeAnimacao
import br.com.threadsmart.core.config.ModoDeFuncionamento
import br.com.threadsmart.core.config.TamanhoDoPainel
import br.com.threadsmart.core.config.TemaDoApp
import br.com.threadsmart.core.inteligencia.CategoriaInteresse
import br.com.threadsmart.core.inteligencia.PerfilInteresses
import br.com.threadsmart.core.modelo.Confianca
import kotlin.test.Test
import kotlin.test.assertEquals

class CodificadorDeConfiguracoesTest {

    private val personalizada = ConfiguracoesApp(
        sessao = ConfiguracaoSessao(ModoDeFuncionamento.PERSONALIZADO, relevanciaMinima = 55),
        guardian = ConfiguracaoGuardian(
            maxPublicacoesPorSessao = 10, maxCurtidasPorSessao = 3, duracaoMaximaSessaoMs = 600_000,
            intervaloEntrePausasMs = 120_000, duracaoPausaMs = 45_000, limiteDiarioPublicacoes = 80,
            limiteDiarioTempoMs = 1_800_000, maxFalhasConsecutivas = 2, maxMudancasInesperadas = 1,
            maxRepeticoesConsecutivas = 2, maxNavegacoesSemProgresso = 2, avisoPercentual = 70
        ),
        reconhecimento = ConfiguracaoReconhecimento(Confianca.de(90), Confianca.de(30)),
        perfil = PerfilInteresses(
            categorias = listOf(
                CategoriaInteresse("Academia", setOf("treino", "hipertrofia"), prioritaria = true),
                CategoriaInteresse("Fé | Reflexões", setOf("a;b", "c\\d"))
            ),
            palavrasDesejadas = setOf("kotlin"),
            palavrasBloqueadas = setOf("spoiler"),
            idiomasPermitidos = setOf("pt", "en"),
            bloquearAnuncios = false, bloquearSpam = true, bloquearRepetidas = false
        ),
        tema = TemaDoApp.ESCURO,
        intensidadeDasAnimacoes = IntensidadeDeAnimacao.REDUZIDA,
        vibracao = false,
        notificacoes = false,
        idioma = IdiomaDoApp.PORTUGUES,
        tamanhoDoPainel = TamanhoDoPainel.GRANDE,
        modoEconomico = true,
        modoDiagnostico = true,
        frequenciaDaAnaliseVisualMs = 2_500,
        toqueAssistido = true,
        navegacaoAssistida = true
    )

    @Test
    fun interacoesAssistidasVemDesligadasPorPadrao() {
        val padrao = CodificadorDeConfiguracoes.deMapa(emptyMap())
        assertEquals(false, padrao.toqueAssistido)
        assertEquals(false, padrao.navegacaoAssistida)
    }

    @Test
    fun padraoFazIdaEVolta() {
        val padrao = ConfiguracoesApp()
        assertEquals(padrao, CodificadorDeConfiguracoes.deMapa(CodificadorDeConfiguracoes.paraMapa(padrao)))
    }

    @Test
    fun configuracaoPersonalizadaFazIdaEVolta() {
        val volta = CodificadorDeConfiguracoes.deMapa(CodificadorDeConfiguracoes.paraMapa(personalizada))
        assertEquals(personalizada.copy(perfil = personalizada.perfil.copy(categorias = personalizada.perfil.categorias.sortedBy { it.nome })), volta)
    }

    @Test
    fun mapaVazioDaOsPadroes() {
        assertEquals(ConfiguracoesApp(), CodificadorDeConfiguracoes.deMapa(emptyMap()))
    }

    @Test
    fun tiposErradosSaoIgnorados() {
        val mapa = mapOf<String, Any?>(
            "app_tema" to 42,
            "app_vibracao" to "sim",
            "guardian_max_publicacoes" to "vinte",
            "perfil_palavras_desejadas" to listOf("nao-e-set")
        )
        assertEquals(ConfiguracoesApp(), CodificadorDeConfiguracoes.deMapa(mapa))
    }

    @Test
    fun enumDesconhecidoVoltaAoPadrao() {
        val mapa = CodificadorDeConfiguracoes.paraMapa(personalizada) + mapOf("app_tema" to "ROXO", "sessao_modo" to "INEXISTENTE")
        val c = CodificadorDeConfiguracoes.deMapa(mapa)
        assertEquals(TemaDoApp.SISTEMA, c.tema)
        assertEquals(ModoDeFuncionamento.INTELIGENTE, c.sessao.modo)
        assertEquals(TamanhoDoPainel.GRANDE, c.tamanhoDoPainel)
    }

    @Test
    fun grupoCorrompidoVoltaAoPadraoSemAfetarOsOutros() {
        val mapa = CodificadorDeConfiguracoes.paraMapa(personalizada) + mapOf(
            "guardian_max_publicacoes" to 0,
            "reconhecimento_confianca_minima" to 10,
            "sessao_relevancia_minima" to 500
        )
        val c = CodificadorDeConfiguracoes.deMapa(mapa)
        assertEquals(ConfiguracaoGuardian(), c.guardian)
        assertEquals(ConfiguracaoReconhecimento(), c.reconhecimento)
        assertEquals(ConfiguracaoSessao(), c.sessao)
        assertEquals(TemaDoApp.ESCURO, c.tema)
        assertEquals(personalizada.perfil.palavrasDesejadas, c.perfil.palavrasDesejadas)
    }

    @Test
    fun frequenciaVisualInvalidaVoltaAoPadrao() {
        val mapa = CodificadorDeConfiguracoes.paraMapa(personalizada) + ("app_frequencia_analise_visual_ms" to 10L)
        assertEquals(1_000L, CodificadorDeConfiguracoes.deMapa(mapa).frequenciaDaAnaliseVisualMs)
    }

    @Test
    fun numerosAceitamIntELongIndistintamente() {
        val mapa = mapOf<String, Any?>("guardian_duracao_sessao_ms" to 900_000, "guardian_max_publicacoes" to 7L)
        val c = CodificadorDeConfiguracoes.deMapa(mapa)
        assertEquals(900_000L, c.guardian.duracaoMaximaSessaoMs)
        assertEquals(7, c.guardian.maxPublicacoesPorSessao)
    }

    @Test
    fun categoriasCorrompidasSaoDescartadasSemQuebrar() {
        val mapa = mapOf<String, Any?>("perfil_categorias" to setOf("Games|1|console;pc", "lixo", "x|7|y"))
        val c = CodificadorDeConfiguracoes.deMapa(mapa)
        assertEquals(listOf("Games"), c.perfil.categorias.map { it.nome })
    }
}
