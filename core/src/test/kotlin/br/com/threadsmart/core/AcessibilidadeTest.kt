package br.com.threadsmart.core

import br.com.threadsmart.core.acessibilidade.AcaoPlanejada
import br.com.threadsmart.core.acessibilidade.ComparadorDeTela
import br.com.threadsmart.core.acessibilidade.DetectorDeSituacaoDaTela
import br.com.threadsmart.core.acessibilidade.DiagnosticoDeArvore
import br.com.threadsmart.core.acessibilidade.ExtratorDePublicacoes
import br.com.threadsmart.core.acessibilidade.NoDeInterface
import br.com.threadsmart.core.acessibilidade.PACOTE_THREADS
import br.com.threadsmart.core.acessibilidade.PlanejadorDeRolagem
import br.com.threadsmart.core.acessibilidade.PoliticaDeInteracao
import br.com.threadsmart.core.acessibilidade.PosCondicao
import br.com.threadsmart.core.acessibilidade.ResultadoDaExtracao
import br.com.threadsmart.core.acessibilidade.RetanguloDeTela
import br.com.threadsmart.core.acessibilidade.SituacaoDaTela
import br.com.threadsmart.core.acessibilidade.VerificadorDePoscondicao
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

class AcessibilidadeTest {
    private val tela = RetanguloDeTela(0, 0, 1080, 2400)
    private val extrator = ExtratorDePublicacoes()
    private val classificador = ClassificadorCurtida()

    private fun botao(rotulo: String, topo: Int, habilitado: Boolean = true, selecionado: Boolean = false) = NoDeInterface(
        classe = "android.widget.ImageView", descricao = rotulo, retangulo = RetanguloDeTela(40, topo, 160, topo + 100),
        clicavel = true, habilitado = habilitado, selecionado = selecionado
    )

    private fun texto(t: String, topo: Int) = NoDeInterface(
        classe = "android.widget.TextView", texto = t, retangulo = RetanguloDeTela(40, topo, 1040, topo + 80)
    )

    private fun publicacao(conteudo: String, rotulo: String, topo: Int, extras: List<NoDeInterface> = emptyList()) = NoDeInterface(
        classe = "android.view.ViewGroup", retangulo = RetanguloDeTela(0, topo, 1080, topo + 400),
        filhos = listOf(texto(conteudo, topo), botao(rotulo, topo + 200), botao("Responder", topo + 200)) + extras
    )

    private fun raiz(vararg filhos: NoDeInterface, pacote: String = PACOTE_THREADS) = NoDeInterface(
        pacote = pacote, classe = "android.widget.FrameLayout", retangulo = tela, filhos = filhos.toList()
    )

    private fun extrair(vararg filhos: NoDeInterface): ResultadoDaExtracao.Extraida {
        val r = extrator.extrair(raiz(*filhos), tela)
        if (r !is ResultadoDaExtracao.Extraida) fail("Esperava extração, mas foi $r")
        return r
    }

    @Test
    fun telasDeOutrosAplicativosNaoSaoLidas() {
        val r = extrator.extrair(raiz(publicacao("um texto de publicação qualquer", "Curtir", 100), pacote = "com.outro.app"), tela)
        assertEquals(ResultadoDaExtracao.ForaDoAlvo, r)
    }

    @Test
    fun telasComCampoDeSenhaNaoSaoLidas() {
        val senha = NoDeInterface(classe = "android.widget.EditText", ehCampoDeSenha = true)
        val r = extrator.extrair(raiz(publicacao("um texto de publicação qualquer", "Curtir", 100), senha), tela)
        assertEquals(ResultadoDaExtracao.TelaSensivel, r)
    }

    @Test
    fun separaVariasPublicacoesComTextoEEstadoDeCurtida() {
        val r = extrair(
            publicacao("primeira publicação sobre treino de hoje", "Curtir", 100),
            publicacao("segunda publicação sobre café da manhã", "Descurtir", 600)
        )
        assertEquals(2, r.publicacoes.size)
        val (primeira, segunda) = r.publicacoes
        assertTrue(primeira.observada.texto.contains("treino"))
        assertFalse(primeira.observada.texto.contains("café"))
        assertTrue(primeira.observada.id != segunda.observada.id)
        assertTrue(classificador.classificar(primeira.observada.evidenciasCurtida).podeSolicitarConfirmacao)
        assertEquals(EstadoCurtida.JA_CURTIDA, classificador.classificar(segunda.observada.evidenciasCurtida).estado)
    }

    @Test
    fun textosDeBotoesNaoEntramNoTextoDaPublicacao() {
        val r = extrair(publicacao("publicação com texto suficiente para id", "Curtir", 100))
        assertFalse(r.publicacoes.single().observada.texto.contains("Responder"))
    }

    @Test
    fun identificadorEhEstavelQuandoAPublicacaoRola() {
        val antes = extrair(publicacao("publicação estável sobre games e consoles", "Curtir", 100)).publicacoes.single()
        val depois = extrair(publicacao("publicação estável sobre games e consoles", "Curtir", 900)).publicacoes.single()
        assertEquals(antes.observada.id, depois.observada.id)
    }

    @Test
    fun publicacaoSemTextoSuficienteNaoTemIdentificacao() {
        val r = extrair(publicacao("oi", "Curtir", 100))
        assertTrue(r.publicacoes.isEmpty())
        assertEquals(1, r.semIdentificacao)
    }

    @Test
    fun curtirComentarioNaoEhTratadoComoPublicacao() {
        val r = extrair(publicacao("um comentário qualquer bem longo aqui", "Curtir comentário", 100))
        assertTrue(r.publicacoes.isEmpty())
    }

    @Test
    fun botaoParcialmenteVisivelOuDesabilitadoViraIndisponivel() {
        val cortado = publicacao("publicação cortada pela borda da tela", "Curtir", 2300)
        val desabilitado = NoDeInterface(
            classe = "android.view.ViewGroup", retangulo = RetanguloDeTela(0, 100, 1080, 500),
            filhos = listOf(texto("publicação com botão desabilitado", 100), botao("Curtir", 300, habilitado = false))
        )
        val r = extrair(cortado, desabilitado)
        r.publicacoes.forEach {
            assertEquals(EstadoCurtida.INDISPONIVEL, classificador.classificar(it.observada.evidenciasCurtida).estado)
        }
        assertEquals(2, r.publicacoes.size)
    }

    @Test
    fun rotuloQueDizCurtirMasEstadoSelecionadoGeraConflito() {
        val noSelecionado = NoDeInterface(
            classe = "android.view.ViewGroup", retangulo = RetanguloDeTela(0, 100, 1080, 500),
            filhos = listOf(texto("publicação com estado contraditório", 100), botao("Curtir", 300, selecionado = true))
        )
        val p = extrair(noSelecionado).publicacoes.single()
        val c = classificador.classificar(p.observada.evidenciasCurtida)
        assertTrue(c.incerto)
        assertFalse(c.podeSolicitarConfirmacao)
    }

    @Test
    fun rotulosEmInglesTambemFuncionam() {
        val r = extrair(
            publicacao("english post about gym and training today", "Like", 100),
            publicacao("another english post about games and consoles", "Unlike", 700)
        )
        assertTrue(classificador.classificar(r.publicacoes[0].observada.evidenciasCurtida).podeSolicitarConfirmacao)
        assertEquals(EstadoCurtida.JA_CURTIDA, classificador.classificar(r.publicacoes[1].observada.evidenciasCurtida).estado)
    }

    @Test
    fun publicacaoUnicaNaoEngoleOsAvisosAoLado() {
        val dialogo = NoDeInterface(classe = "android.view.ViewGroup", filhos = listOf(texto("Ação bloqueada", 1200)))
        val barra = NoDeInterface(classe = "android.view.ViewGroup", filhos = listOf(texto("Início", 2300)))
        val r = extrair(publicacao("única publicação visível na tela agora", "Curtir", 100), dialogo, barra)
        assertEquals(1, r.publicacoes.size)
        assertTrue(r.textosForaDasPublicacoes.contains("Ação bloqueada"))
        assertTrue(r.textosForaDasPublicacoes.contains("Início"))
        assertFalse(r.textosForaDasPublicacoes.any { it.contains("única publicação") })
    }

    @Test
    fun publicacoesSaoOrdenadasDeCimaParaBaixo() {
        val r = extrair(
            publicacao("publicação de baixo com bastante texto", "Curtir", 900),
            publicacao("publicação de cima com bastante texto", "Curtir", 100)
        )
        assertTrue(r.publicacoes[0].retangulo.topo < r.publicacoes[1].retangulo.topo)
    }

    @Test
    fun fracaoVisivelDoRetangulo() {
        assertEquals(1.0, RetanguloDeTela(0, 0, 100, 100).fracaoVisivelEm(RetanguloDeTela(0, 0, 200, 200)))
        assertEquals(0.5, RetanguloDeTela(0, 150, 100, 250).fracaoVisivelEm(RetanguloDeTela(0, 0, 200, 200)))
        assertEquals(0.0, RetanguloDeTela(0, 300, 100, 400).fracaoVisivelEm(RetanguloDeTela(0, 0, 200, 200)))
        assertEquals(0.0, RetanguloDeTela(5, 5, 5, 5).fracaoVisivelEm(RetanguloDeTela(0, 0, 200, 200)))
    }

    @Test
    fun situacaoDaTelaReconheceOfflineECarregando() {
        val detector = DetectorDeSituacaoDaTela()
        val normal = raiz(publicacao("publicação normal com bastante texto", "Curtir", 100))
        assertEquals(SituacaoDaTela.NORMAL, detector.analisar(normal, listOf("Início")))
        assertEquals(SituacaoDaTela.SEM_CONEXAO, detector.analisar(normal, listOf("Sem conexão com a internet")))
        assertEquals(SituacaoDaTela.SEM_CONEXAO, detector.analisar(normal, listOf("You're offline")))
        assertEquals(SituacaoDaTela.CARREGANDO, detector.analisar(normal, listOf("Carregando...")))
        val comProgresso = raiz(NoDeInterface(classe = "android.widget.ProgressBar"))
        assertEquals(SituacaoDaTela.CARREGANDO, detector.analisar(comProgresso, emptyList()))
        assertEquals(SituacaoDaTela.SEM_CONEXAO, detector.analisar(comProgresso, listOf("No internet connection")))
    }

    @Test
    fun progressoDeMidiaNaoBloqueiaPublicacaoVisivel() {
        val detector = DetectorDeSituacaoDaTela()
        val progresso = NoDeInterface(classe = "android.widget.ProgressBar")
        val feed = raiz(publicacao("publicação válida com vídeo", "Curtir", 100, listOf(progresso)))
        assertEquals(SituacaoDaTela.NORMAL, detector.analisar(feed, emptyList(), haPublicacaoVisivel = true))
        assertEquals(SituacaoDaTela.CARREGANDO, detector.analisar(feed, emptyList(), haPublicacaoVisivel = false))
    }

    @Test
    fun avisoGlobalContinuaPrioritarioMesmoComPublicacaoVisivel() {
        val detector = DetectorDeSituacaoDaTela()
        val feed = raiz(publicacao("publicação normal com texto", "Curtir", 100))
        assertEquals(SituacaoDaTela.CARREGANDO, detector.analisar(feed, listOf("Carregando"), true))
        assertEquals(SituacaoDaTela.SEM_CONEXAO, detector.analisar(feed, listOf("Sem conexão"), true))
    }

    @Test
    fun progressoInvisivelNaoBloqueiaLeitura() {
        val feed = raiz(NoDeInterface(classe = "android.widget.ProgressBar", visivelAoUsuario = false))
        assertEquals(SituacaoDaTela.NORMAL, DetectorDeSituacaoDaTela().analisar(feed, emptyList()))
    }

    @Test
    fun botaoInvisivelNaoPodeGerarConfirmacao() {
        val post = publicacao("publicação válida com texto suficiente", "Curtir", 100)
        val invisivel = post.copy(filhos = post.filhos.map { if (it.descricao == "Curtir") it.copy(visivelAoUsuario = false) else it })
        val p = extrair(invisivel).publicacoes.single()
        assertEquals(0.0, p.fracaoVisivelDoBotao)
        assertFalse(classificador.classificar(p.observada.evidenciasCurtida).podeSolicitarConfirmacao)
    }

    @Test
    fun rolagemEhDeterministicaEDentroDaTela() {
        val cima = PlanejadorDeRolagem.paraProximaPublicacao(tela)
        assertEquals(cima, PlanejadorDeRolagem.paraProximaPublicacao(tela))
        assertTrue(cima.y1 < cima.y0)
        assertEquals(cima.x0, cima.x1)
        assertTrue(cima.y0 in 0..tela.altura && cima.y1 in 0..tela.altura)
        val baixo = PlanejadorDeRolagem.paraPublicacaoAnterior(tela)
        assertTrue(baixo.y1 > baixo.y0)
        assertTrue(baixo.y0 in 0..tela.altura && baixo.y1 in 0..tela.altura)
        assertEquals(PlanejadorDeRolagem.DURACAO_PADRAO_MS, cima.duracaoMs)
        assertFailsWith<IllegalArgumentException> { PlanejadorDeRolagem.paraProximaPublicacao(tela, 0.0) }
        assertFailsWith<IllegalArgumentException> { PlanejadorDeRolagem.paraProximaPublicacao(tela, 0.95) }
    }

    @Test
    fun comparadorDetectaSeARolagemProgrediu() {
        assertTrue(ComparadorDeTela.progrediu(setOf("a", "b"), setOf("b", "c")))
        assertFalse(ComparadorDeTela.progrediu(setOf("a", "b"), setOf("b", "a")))
        assertFalse(ComparadorDeTela.progrediu(emptySet(), emptySet()))
    }

    @Test
    fun interacoesPorPadraoApenasOrientamOUsuario() {
        assertEquals(AcaoPlanejada.ORIENTAR_O_USUARIO, PoliticaDeInteracao.paraCurtida(toqueAssistido = false))
        assertEquals(AcaoPlanejada.TOCAR_NO_BOTAO, PoliticaDeInteracao.paraCurtida(toqueAssistido = true))
        assertEquals(AcaoPlanejada.ORIENTAR_O_USUARIO, PoliticaDeInteracao.paraRolagem(navegacaoAssistida = false))
        assertEquals(AcaoPlanejada.TOCAR_NO_BOTAO, PoliticaDeInteracao.paraRolagem(navegacaoAssistida = true))
    }

    @Test
    fun poscondicaoConfereAPublicacaoNaTelaDepoisDaAcao() {
        val verificador = VerificadorDePoscondicao()
        val antes = extrair(publicacao("publicação para verificar depois da curtida", "Curtir", 100))
        val id = antes.publicacoes.single().observada.id

        val curtida = extrator.extrair(raiz(publicacao("publicação para verificar depois da curtida", "Descurtir", 100)), tela)
        assertEquals(PosCondicao.CURTIDA_CONFIRMADA, verificador.verificar(curtida, id))

        val igual = extrator.extrair(raiz(publicacao("publicação para verificar depois da curtida", "Curtir", 100)), tela)
        assertEquals(PosCondicao.NAO_ALTEROU, verificador.verificar(igual, id))

        val outra = extrator.extrair(raiz(publicacao("uma publicação completamente diferente da anterior", "Curtir", 100)), tela)
        assertEquals(PosCondicao.PUBLICACAO_NAO_VISIVEL, verificador.verificar(outra, id))

        val fora = extrator.extrair(raiz(publicacao("qualquer", "Curtir", 100), pacote = "com.outro"), tela)
        assertEquals(PosCondicao.INCERTA, verificador.verificar(fora, id))
    }

    @Test
    fun diagnosticoRedigeTextosLongosEMantemRotulosCurtos() {
        val conteudo = "este é o conteúdo privado de uma publicação com bastante texto"
        val relatorio = DiagnosticoDeArvore.formatar(raiz(publicacao(conteudo, "Curtir", 100)))
        assertFalse(relatorio.contains("privado"))
        assertTrue(relatorio.contains("<${conteudo.length} caracteres>"))
        assertTrue(relatorio.contains("desc=\"Curtir\""))
        assertTrue(relatorio.contains("clicavel"))
        val completo = DiagnosticoDeArvore.formatar(raiz(publicacao(conteudo, "Curtir", 100)), redigirTextos = false)
        assertTrue(completo.contains("privado"))
    }

    @Test
    fun diagnosticoRedigeTambemTextoPrivadoCurto() {
        val r = DiagnosticoDeArvore.formatar(raiz(texto("Meu telefone", 100), botao("Maria Silva", 200)))
        assertFalse(r.contains("Meu telefone"))
        assertFalse(r.contains("Maria Silva"))
    }

    @Test
    fun diagnosticoNuncaExportaTelaComSenha() {
        val r = DiagnosticoDeArvore.formatar(raiz(NoDeInterface(texto = "segredo", ehCampoDeSenha = true)), redigirTextos = false)
        assertFalse(r.contains("segredo"))
        assertTrue(r.contains("sensível"))
    }

    @Test
    fun diagnosticoTruncaArvoresGigantes() {
        val filhos = List(1_000) { NoDeInterface(classe = "android.widget.TextView") }
        val relatorio = DiagnosticoDeArvore.formatar(NoDeInterface(classe = "android.widget.FrameLayout", filhos = filhos))
        assertTrue(relatorio.contains("truncado"))
    }
}
