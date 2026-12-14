package br.com.threadsmart.core.acessibilidade

data class GestoDeRolagem(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val duracaoMs: Long)

/**
 * Planeja gestos de rolagem. O gesto é sempre determinístico e uniforme, sem variação aleatória de
 * trajetória ou de tempo: o aplicativo não tenta se passar por um uso humano.
 */
object PlanejadorDeRolagem {
    const val DURACAO_PADRAO_MS = 350L

    /** Desliza para cima, levando a próxima publicação para a área visível. */
    fun paraProximaPublicacao(tela: RetanguloDeTela, fracaoDaAltura: Double = 0.45): GestoDeRolagem =
        gesto(tela, fracaoDaAltura, paraCima = true)

    /** Desliza para baixo, voltando à publicação anterior. */
    fun paraPublicacaoAnterior(tela: RetanguloDeTela, fracaoDaAltura: Double = 0.45): GestoDeRolagem =
        gesto(tela, fracaoDaAltura, paraCima = false)

    private fun gesto(tela: RetanguloDeTela, fracaoDaAltura: Double, paraCima: Boolean): GestoDeRolagem {
        require(fracaoDaAltura > 0.0 && fracaoDaAltura <= 0.8) { "A fração da altura deve estar entre 0 e 0,8." }
        val deslocamento = (tela.altura * fracaoDaAltura).toInt()
        val meio = tela.topo + (tela.altura * 0.6).toInt()
        val inicio = if (paraCima) meio + deslocamento / 2 else meio - deslocamento / 2
        val fim = if (paraCima) inicio - deslocamento else inicio + deslocamento
        return GestoDeRolagem(tela.centroX, inicio, tela.centroX, fim, DURACAO_PADRAO_MS)
    }
}

object ComparadorDeTela {
    /** A rolagem progrediu quando o conjunto de publicações visíveis mudou. */
    fun progrediu(antes: Set<String>, depois: Set<String>): Boolean = antes != depois
}

/** Como uma ação aprovada pelo usuário é executada. */
enum class AcaoPlanejada { TOCAR_NO_BOTAO, ORIENTAR_O_USUARIO }

/**
 * Por padrão o aplicativo apenas orienta: quem toca no coração e quem rola a tela é o usuário.
 * O toque e a rolagem pelo aplicativo são opcionais e ficam desligados até o usuário ativá-los.
 */
object PoliticaDeInteracao {
    fun paraCurtida(toqueAssistido: Boolean): AcaoPlanejada =
        if (toqueAssistido) AcaoPlanejada.TOCAR_NO_BOTAO else AcaoPlanejada.ORIENTAR_O_USUARIO

    fun paraRolagem(navegacaoAssistida: Boolean): AcaoPlanejada =
        if (navegacaoAssistida) AcaoPlanejada.TOCAR_NO_BOTAO else AcaoPlanejada.ORIENTAR_O_USUARIO
}

enum class PosCondicao { CURTIDA_CONFIRMADA, NAO_ALTEROU, PUBLICACAO_NAO_VISIVEL, INCERTA }

/** Verifica o resultado de uma curtida olhando a tela de novo, em vez de confiar no comando enviado. */
class VerificadorDePoscondicao(
    private val classificador: br.com.threadsmart.core.reconhecimento.ClassificadorCurtida =
        br.com.threadsmart.core.reconhecimento.ClassificadorCurtida()
) {
    fun verificar(depois: ResultadoDaExtracao, idPublicacao: String): PosCondicao {
        if (depois !is ResultadoDaExtracao.Extraida) return PosCondicao.INCERTA
        val publicacao = depois.publicacoes.firstOrNull { it.observada.id == idPublicacao }
            ?: return PosCondicao.PUBLICACAO_NAO_VISIVEL
        val classificacao = classificador.classificar(publicacao.observada.evidenciasCurtida)
        return when {
            classificacao.incerto -> PosCondicao.INCERTA
            classificacao.estado == br.com.threadsmart.core.modelo.EstadoCurtida.JA_CURTIDA -> PosCondicao.CURTIDA_CONFIRMADA
            classificacao.estado == br.com.threadsmart.core.modelo.EstadoCurtida.NAO_CURTIDA -> PosCondicao.NAO_ALTEROU
            else -> PosCondicao.INCERTA
        }
    }
}
