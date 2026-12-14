package br.com.threadsmart.core

import br.com.threadsmart.core.config.ConfiguracaoReconhecimento
import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.modelo.FonteEvidencia
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClassificadorCurtidaTest {
    private val classificador = ClassificadorCurtida()

    private fun ev(fonte: FonteEvidencia, estado: EstadoCurtida, confianca: Int) =
        EvidenciaCurtida(fonte, estado, Confianca.de(confianca))

    @Test
    fun semanticaConfiavelDeNaoCurtidaPodeSolicitarConfirmacao() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, 95)))
        assertEquals(EstadoCurtida.NAO_CURTIDA, r.estado)
        assertFalse(r.incerto)
        assertTrue(r.podeSolicitarConfirmacao)
    }

    @Test
    fun hipoteseExclusivamenteVisualNuncaGeraAcao() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, 100)))
        assertTrue(r.incerto)
        assertEquals(EstadoCurtida.DESCONHECIDO, r.estado)
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun visualMaisModeloConcordandoCorroboram() {
        val r = classificador.classificar(
            listOf(
                ev(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, 90),
                ev(FonteEvidencia.MODELO, EstadoCurtida.NAO_CURTIDA, 90)
            )
        )
        assertEquals(EstadoCurtida.NAO_CURTIDA, r.estado)
        assertTrue(r.podeSolicitarConfirmacao)
    }

    @Test
    fun evidenciasConflitantesViramIncertas() {
        val r = classificador.classificar(
            listOf(
                ev(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, 90),
                ev(FonteEvidencia.VISUAL, EstadoCurtida.JA_CURTIDA, 80)
            )
        )
        assertTrue(r.incerto)
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun publicacaoJaCurtidaNuncaPedeConfirmacaoParaCurtir() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.JA_CURTIDA, 92)))
        assertEquals(EstadoCurtida.JA_CURTIDA, r.estado)
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun jaCurtidaVisualMesmoSemCorroboracaoBloqueiaCurtida() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.VISUAL, EstadoCurtida.JA_CURTIDA, 100)))
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun confiancaBaixaViraIncerta() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, 60)))
        assertTrue(r.incerto)
    }

    @Test
    fun semEvidenciasEhDesconhecido() {
        val r = classificador.classificar(emptyList())
        assertEquals(EstadoCurtida.DESCONHECIDO, r.estado)
        assertTrue(r.incerto)
    }

    @Test
    fun evidenciasDesconhecidasSaoIgnoradas() {
        val r = classificador.classificar(listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.DESCONHECIDO, 100)))
        assertTrue(r.incerto)
    }

    @Test
    fun publicacaoRepetidaTemPrioridade() {
        val r = classificador.classificar(
            listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, 99)),
            publicacaoRepetida = true
        )
        assertEquals(EstadoCurtida.REPETIDA, r.estado)
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun elementoIndisponivelNaoGeraAcao() {
        val r = classificador.classificar(
            listOf(
                ev(FonteEvidencia.SEMANTICA, EstadoCurtida.INDISPONIVEL, 95),
                ev(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, 90)
            )
        )
        assertEquals(EstadoCurtida.INDISPONIVEL, r.estado)
        assertFalse(r.podeSolicitarConfirmacao)
    }

    @Test
    fun repeticoesDaMesmaFonteNaoInflamAConfianca() {
        val r = classificador.classificar(List(10) { ev(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, 50) })
        assertTrue(r.incerto)
    }

    @Test
    fun confiancaMinimaConfiguravelEhRespeitada() {
        val exigente = ClassificadorCurtida(ConfiguracaoReconhecimento(confiancaMinima = Confianca.de(99)))
        val r = exigente.classificar(listOf(ev(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, 95)))
        assertTrue(r.incerto)
    }

    @Test
    fun configuracaoInvalidaEhRejeitada() {
        assertFailsWith<IllegalArgumentException> {
            ConfiguracaoReconhecimento(confiancaMinima = Confianca.de(30), limiarConflito = Confianca.de(40))
        }
    }

    @Test
    fun confiancaEhLimitadaDe0a100() {
        assertEquals(0, Confianca.de(-5).percentual)
        assertEquals(100, Confianca.de(250).percentual)
        assertEquals(50, Confianca.deFracao(0.5).percentual)
    }
}
