package br.com.threadsmart.core.config

import br.com.threadsmart.core.inteligencia.PerfilInteresses
import br.com.threadsmart.core.modelo.Confianca

/**
 * Converte [ConfiguracoesApp] para um mapa simples (nome -> Int, Long, Boolean, String ou Set<String>)
 * e de volta. É a única lógica de persistência de configurações: o adaptador Android apenas grava
 * e lê esse mapa no DataStore, o que mantém todo o resto testável em Kotlin puro.
 *
 * Valores ausentes, de tipo errado ou inválidos nunca quebram o aplicativo: cada grupo de
 * configurações volta ao seu padrão se os dados estiverem corrompidos.
 */
object CodificadorDeConfiguracoes {

    private object K {
        const val MODO = "sessao_modo"
        const val RELEVANCIA_MINIMA = "sessao_relevancia_minima"

        const val G_MAX_PUBLICACOES = "guardian_max_publicacoes"
        const val G_MAX_CURTIDAS = "guardian_max_curtidas"
        const val G_DURACAO_SESSAO = "guardian_duracao_sessao_ms"
        const val G_INTERVALO_PAUSAS = "guardian_intervalo_pausas_ms"
        const val G_DURACAO_PAUSA = "guardian_duracao_pausa_ms"
        const val G_LIMITE_DIARIO_PUBLICACOES = "guardian_limite_diario_publicacoes"
        const val G_LIMITE_DIARIO_TEMPO = "guardian_limite_diario_tempo_ms"
        const val G_MAX_FALHAS = "guardian_max_falhas"
        const val G_MAX_MUDANCAS = "guardian_max_mudancas"
        const val G_MAX_REPETICOES = "guardian_max_repeticoes"
        const val G_MAX_NAVEGACOES = "guardian_max_navegacoes_sem_progresso"
        const val G_AVISO = "guardian_aviso_percentual"

        const val R_CONFIANCA_MINIMA = "reconhecimento_confianca_minima"
        const val R_LIMIAR_CONFLITO = "reconhecimento_limiar_conflito"

        const val P_CATEGORIAS = "perfil_categorias"
        const val P_DESEJADAS = "perfil_palavras_desejadas"
        const val P_BLOQUEADAS = "perfil_palavras_bloqueadas"
        const val P_IDIOMAS = "perfil_idiomas_permitidos"
        const val P_ANUNCIOS = "perfil_bloquear_anuncios"
        const val P_SPAM = "perfil_bloquear_spam"
        const val P_REPETIDAS = "perfil_bloquear_repetidas"

        const val TEMA = "app_tema"
        const val ANIMACOES = "app_animacoes"
        const val VIBRACAO = "app_vibracao"
        const val NOTIFICACOES = "app_notificacoes"
        const val IDIOMA = "app_idioma"
        const val PAINEL = "app_tamanho_painel"
        const val ECONOMICO = "app_modo_economico"
        const val DIAGNOSTICO = "app_modo_diagnostico"
        const val FREQUENCIA_VISUAL = "app_frequencia_analise_visual_ms"
        const val TOQUE_ASSISTIDO = "app_toque_assistido"
        const val NAVEGACAO_ASSISTIDA = "app_navegacao_assistida"
    }

    fun paraMapa(c: ConfiguracoesApp): Map<String, Any> {
        val g = c.guardian
        val p = c.perfil
        return mapOf(
            K.MODO to c.sessao.modo.name,
            K.RELEVANCIA_MINIMA to c.sessao.relevanciaMinima,

            K.G_MAX_PUBLICACOES to g.maxPublicacoesPorSessao,
            K.G_MAX_CURTIDAS to g.maxCurtidasPorSessao,
            K.G_DURACAO_SESSAO to g.duracaoMaximaSessaoMs,
            K.G_INTERVALO_PAUSAS to g.intervaloEntrePausasMs,
            K.G_DURACAO_PAUSA to g.duracaoPausaMs,
            K.G_LIMITE_DIARIO_PUBLICACOES to g.limiteDiarioPublicacoes,
            K.G_LIMITE_DIARIO_TEMPO to g.limiteDiarioTempoMs,
            K.G_MAX_FALHAS to g.maxFalhasConsecutivas,
            K.G_MAX_MUDANCAS to g.maxMudancasInesperadas,
            K.G_MAX_REPETICOES to g.maxRepeticoesConsecutivas,
            K.G_MAX_NAVEGACOES to g.maxNavegacoesSemProgresso,
            K.G_AVISO to g.avisoPercentual,

            K.R_CONFIANCA_MINIMA to c.reconhecimento.confiancaMinima.percentual,
            K.R_LIMIAR_CONFLITO to c.reconhecimento.limiarConflito.percentual,

            K.P_CATEGORIAS to p.categorias.map { CodificadorDePerfil.codificar(it) }.toSet(),
            K.P_DESEJADAS to p.palavrasDesejadas,
            K.P_BLOQUEADAS to p.palavrasBloqueadas,
            K.P_IDIOMAS to p.idiomasPermitidos,
            K.P_ANUNCIOS to p.bloquearAnuncios,
            K.P_SPAM to p.bloquearSpam,
            K.P_REPETIDAS to p.bloquearRepetidas,

            K.TEMA to c.tema.name,
            K.ANIMACOES to c.intensidadeDasAnimacoes.name,
            K.VIBRACAO to c.vibracao,
            K.NOTIFICACOES to c.notificacoes,
            K.IDIOMA to c.idioma.name,
            K.PAINEL to c.tamanhoDoPainel.name,
            K.ECONOMICO to c.modoEconomico,
            K.DIAGNOSTICO to c.modoDiagnostico,
            K.FREQUENCIA_VISUAL to c.frequenciaDaAnaliseVisualMs,
            K.TOQUE_ASSISTIDO to c.toqueAssistido,
            K.NAVEGACAO_ASSISTIDA to c.navegacaoAssistida
        )
    }

    fun deMapa(m: Map<String, Any?>): ConfiguracoesApp {
        val padrao = ConfiguracoesApp()
        val pg = padrao.guardian

        val sessao = valido(padrao.sessao) {
            ConfiguracaoSessao(
                modo = enumOuPadrao(m, K.MODO, padrao.sessao.modo),
                relevanciaMinima = inteiro(m, K.RELEVANCIA_MINIMA, padrao.sessao.relevanciaMinima)
            )
        }
        val guardian = valido(pg) {
            ConfiguracaoGuardian(
                maxPublicacoesPorSessao = inteiro(m, K.G_MAX_PUBLICACOES, pg.maxPublicacoesPorSessao),
                maxCurtidasPorSessao = inteiro(m, K.G_MAX_CURTIDAS, pg.maxCurtidasPorSessao),
                duracaoMaximaSessaoMs = longo(m, K.G_DURACAO_SESSAO, pg.duracaoMaximaSessaoMs),
                intervaloEntrePausasMs = longo(m, K.G_INTERVALO_PAUSAS, pg.intervaloEntrePausasMs),
                duracaoPausaMs = longo(m, K.G_DURACAO_PAUSA, pg.duracaoPausaMs),
                limiteDiarioPublicacoes = inteiro(m, K.G_LIMITE_DIARIO_PUBLICACOES, pg.limiteDiarioPublicacoes),
                limiteDiarioTempoMs = longo(m, K.G_LIMITE_DIARIO_TEMPO, pg.limiteDiarioTempoMs),
                maxFalhasConsecutivas = inteiro(m, K.G_MAX_FALHAS, pg.maxFalhasConsecutivas),
                maxMudancasInesperadas = inteiro(m, K.G_MAX_MUDANCAS, pg.maxMudancasInesperadas),
                maxRepeticoesConsecutivas = inteiro(m, K.G_MAX_REPETICOES, pg.maxRepeticoesConsecutivas),
                maxNavegacoesSemProgresso = inteiro(m, K.G_MAX_NAVEGACOES, pg.maxNavegacoesSemProgresso),
                avisoPercentual = inteiro(m, K.G_AVISO, pg.avisoPercentual)
            )
        }
        val reconhecimento = valido(padrao.reconhecimento) {
            ConfiguracaoReconhecimento(
                confiancaMinima = Confianca.de(inteiro(m, K.R_CONFIANCA_MINIMA, padrao.reconhecimento.confiancaMinima.percentual)),
                limiarConflito = Confianca.de(inteiro(m, K.R_LIMIAR_CONFLITO, padrao.reconhecimento.limiarConflito.percentual))
            )
        }
        val pp = padrao.perfil
        val perfil = PerfilInteresses(
            categorias = conjunto(m, K.P_CATEGORIAS)?.mapNotNull { CodificadorDePerfil.decodificar(it) }
                ?.sortedBy { it.nome } ?: pp.categorias,
            palavrasDesejadas = conjunto(m, K.P_DESEJADAS) ?: pp.palavrasDesejadas,
            palavrasBloqueadas = conjunto(m, K.P_BLOQUEADAS) ?: pp.palavrasBloqueadas,
            idiomasPermitidos = conjunto(m, K.P_IDIOMAS) ?: pp.idiomasPermitidos,
            bloquearAnuncios = booleano(m, K.P_ANUNCIOS, pp.bloquearAnuncios),
            bloquearSpam = booleano(m, K.P_SPAM, pp.bloquearSpam),
            bloquearRepetidas = booleano(m, K.P_REPETIDAS, pp.bloquearRepetidas)
        )
        val frequencia = longo(m, K.FREQUENCIA_VISUAL, padrao.frequenciaDaAnaliseVisualMs)
            .takeIf { it >= ConfiguracoesApp.FREQUENCIA_MINIMA_MS } ?: padrao.frequenciaDaAnaliseVisualMs

        return ConfiguracoesApp(
            sessao = sessao,
            guardian = guardian,
            reconhecimento = reconhecimento,
            perfil = perfil,
            tema = enumOuPadrao(m, K.TEMA, padrao.tema),
            intensidadeDasAnimacoes = enumOuPadrao(m, K.ANIMACOES, padrao.intensidadeDasAnimacoes),
            vibracao = booleano(m, K.VIBRACAO, padrao.vibracao),
            notificacoes = booleano(m, K.NOTIFICACOES, padrao.notificacoes),
            idioma = enumOuPadrao(m, K.IDIOMA, padrao.idioma),
            tamanhoDoPainel = enumOuPadrao(m, K.PAINEL, padrao.tamanhoDoPainel),
            modoEconomico = booleano(m, K.ECONOMICO, padrao.modoEconomico),
            modoDiagnostico = booleano(m, K.DIAGNOSTICO, padrao.modoDiagnostico),
            frequenciaDaAnaliseVisualMs = frequencia,
            toqueAssistido = booleano(m, K.TOQUE_ASSISTIDO, padrao.toqueAssistido),
            navegacaoAssistida = booleano(m, K.NAVEGACAO_ASSISTIDA, padrao.navegacaoAssistida)
        )
    }

    private fun <T> valido(padrao: T, construir: () -> T): T =
        try {
            construir()
        } catch (_: IllegalArgumentException) {
            padrao
        }

    private fun inteiro(m: Map<String, Any?>, chave: String, padrao: Int): Int =
        (m[chave] as? Number)?.toInt() ?: padrao

    private fun longo(m: Map<String, Any?>, chave: String, padrao: Long): Long =
        (m[chave] as? Number)?.toLong() ?: padrao

    private fun booleano(m: Map<String, Any?>, chave: String, padrao: Boolean): Boolean =
        m[chave] as? Boolean ?: padrao

    private fun conjunto(m: Map<String, Any?>, chave: String): Set<String>? =
        (m[chave] as? Set<*>)?.filterIsInstance<String>()?.toSet()

    private inline fun <reified T : Enum<T>> enumOuPadrao(m: Map<String, Any?>, chave: String, padrao: T): T {
        val nome = m[chave] as? String ?: return padrao
        return enumValues<T>().firstOrNull { it.name == nome } ?: padrao
    }
}
