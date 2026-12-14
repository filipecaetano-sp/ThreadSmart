package br.com.threadsmart.core

import br.com.threadsmart.core.protecao.DetectorRestricoes
import br.com.threadsmart.core.protecao.OrigemTexto
import br.com.threadsmart.core.protecao.TipoAlerta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DetectorRestricoesTest {
    private val detector = DetectorRestricoes()

    private fun tipos(texto: String) = detector.analisar(listOf(texto)).alertas.map { it.tipo }

    @Test
    fun detectaAvisosEmPortugues() {
        assertEquals(listOf(TipoAlerta.TENTE_NOVAMENTE_MAIS_TARDE), tipos("Tente novamente mais tarde."))
        assertEquals(listOf(TipoAlerta.ACAO_BLOQUEADA), tipos("Ação bloqueada"))
        assertEquals(listOf(TipoAlerta.ATIVIDADE_SUSPEITA), tipos("Detectamos atividade suspeita na sua conta"))
        assertEquals(listOf(TipoAlerta.COMPORTAMENTO_AUTOMATIZADO), tipos("Comportamento automatizado detectado"))
        assertEquals(listOf(TipoAlerta.CONTA_RESTRITA), tipos("Sua conta restrita não pode curtir"))
        assertEquals(listOf(TipoAlerta.CONTA_SUSPENSA), tipos("Conta suspensa"))
        assertEquals(listOf(TipoAlerta.VERIFICACAO_DE_IDENTIDADE), tipos("Confirme sua identidade para continuar"))
        assertEquals(listOf(TipoAlerta.CAPTCHA), tipos("Marque a caixa: não sou um robô"))
    }

    @Test
    fun detectaAvisosEmIngles() {
        assertEquals(listOf(TipoAlerta.TENTE_NOVAMENTE_MAIS_TARDE), tipos("Please TRY AGAIN LATER"))
        assertEquals(listOf(TipoAlerta.ACAO_BLOQUEADA), tipos("Action Blocked"))
        assertEquals(listOf(TipoAlerta.ATIVIDADE_SUSPEITA), tipos("We noticed suspicious activity"))
        assertEquals(listOf(TipoAlerta.COMPORTAMENTO_AUTOMATIZADO), tipos("Automated behavior detected"))
        assertEquals(listOf(TipoAlerta.CONTA_SUSPENSA), tipos("Your account suspended"))
        assertEquals(listOf(TipoAlerta.LIMITE_DE_REQUISICOES), tipos("Rate limit exceeded"))
        assertEquals(listOf(TipoAlerta.LIMITE_DE_REQUISICOES), tipos("Error: too many requests"))
        assertEquals(listOf(TipoAlerta.CAPTCHA), tipos("Complete the CAPTCHA"))
        assertEquals(listOf(TipoAlerta.VERIFICACAO_DE_IDENTIDADE), tipos("Please verify your identity"))
    }

    @Test
    fun ignoraAcentosCaixaEPontuacao() {
        assertTrue(detector.analisar(listOf("AÇÃO... BLOQUEADA!!!")).detectada)
        assertTrue(detector.analisar(listOf("tente   novamente\nmais   tarde")).detectada)
    }

    @Test
    fun detectaVariosAlertasEmTextosDiferentes() {
        val r = detector.analisar(listOf("Ação bloqueada", "Atividade suspeita", "texto qualquer"))
        assertEquals(setOf(TipoAlerta.ACAO_BLOQUEADA, TipoAlerta.ATIVIDADE_SUSPEITA), r.alertas.map { it.tipo }.toSet())
    }

    @Test
    fun textoNormalDoAplicativoNaoDisparaAlerta() {
        val textos = listOf(
            "Curtir", "Responder", "Compartilhar", "Seguindo", "Para você", "Like", "Reply", "Following",
            "Hoje o treino foi pesado, amanhã tem mais", "He said he would try again after lunch"
        )
        assertFalse(detector.analisar(textos).detectada)
    }

    @Test
    fun naoCasaComPartesDePalavras() {
        assertFalse(detector.analisar(listOf("recaptchas e capturas")).detectada)
        assertFalse(detector.analisar(listOf("acao bloqueadas")).detectada)
    }

    @Test
    fun conteudoDePublicacoesNuncaDisparaAlerta() {
        val r = detector.analisar(listOf("Meu perfil foi: conta suspensa, tente novamente mais tarde"), OrigemTexto.CONTEUDO_DE_PUBLICACAO)
        assertFalse(r.detectada)
    }

    @Test
    fun descricaoInformaOsAlertas() {
        val r = detector.analisar(listOf("Action blocked"))
        assertTrue(r.descricao().contains("ACAO_BLOQUEADA"))
    }
}
