package br.com.threadsmart.core.acessibilidade

import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.modelo.FonteEvidencia
import br.com.threadsmart.core.sessao.PublicacaoObservada
import br.com.threadsmart.core.util.Texto
import java.security.MessageDigest

const val PACOTE_THREADS = "com.instagram.barcelona"

/**
 * Rótulos dos botões de curtir. São HIPÓTESES baseadas em textos comuns em português e inglês e
 * precisam ser calibradas no aparelho real com o diagnóstico de árvore: a Meta não documenta a
 * estrutura interna do aplicativo, que pode mudar a qualquer atualização.
 */
data class DicionarioDeRotulos(
    val naoCurtido: Set<String> = setOf("curtir", "like"),
    val curtido: Set<String> = setOf("descurtir", "curtido", "curtida", "unlike", "liked"),
    /** Rótulos que indicam outro tipo de botão de curtir (por exemplo, curtir um comentário). */
    val exclusoes: Set<String> = setOf("comentario", "comment", "resposta", "reply")
) {
    internal val naoCurtidoNormalizado = naoCurtido.map { Texto.normalizar(it) }
    internal val curtidoNormalizado = curtido.map { Texto.normalizar(it) }
    internal val exclusoesNormalizadas = exclusoes.map { Texto.normalizar(it) }
}

data class PublicacaoExtraida(
    val observada: PublicacaoObservada,
    /** Nó do botão de curtir (cópia); a camada Android o relaciona ao nó real. */
    val botaoCurtir: NoDeInterface,
    val fracaoVisivelDoBotao: Double,
    val retangulo: RetanguloDeTela
)

sealed interface ResultadoDaExtracao {
    /** A tela não é do Threads: nada é lido. */
    data object ForaDoAlvo : ResultadoDaExtracao

    /** Há um campo de senha na tela: nada é lido. */
    data object TelaSensivel : ResultadoDaExtracao

    data class Extraida(
        val publicacoes: List<PublicacaoExtraida>,
        /** Textos fora das publicações (diálogos, avisos, banners, botões de navegação). */
        val textosForaDasPublicacoes: List<String>,
        /** Botões de curtir encontrados em que não foi possível formar um identificador estável. */
        val semIdentificacao: Int
    ) : ResultadoDaExtracao
}

/**
 * Identifica publicações na árvore de acessibilidade do Threads. Cada botão de curtir define uma
 * publicação: o contêiner é o maior ancestral (abaixo da raiz) que contém exatamente um botão. Somente o pacote do
 * Threads é lido e telas com campo de senha são ignoradas por completo.
 */
class ExtratorDePublicacoes(
    private val dicionario: DicionarioDeRotulos = DicionarioDeRotulos(),
    private val pacoteAlvo: String = PACOTE_THREADS,
    private val fracaoMinimaVisivel: Double = 0.9
) {
    private class Info(val no: NoDeInterface, val pai: Info?) {
        val filhos = ArrayList<Info>()
        var candidatos = 0
        var ehCandidato = false
    }

    fun extrair(raiz: NoDeInterface, tela: RetanguloDeTela): ResultadoDaExtracao {
        if (raiz.pacote != pacoteAlvo) return ResultadoDaExtracao.ForaDoAlvo
        var temSenha = false
        raiz.percorrer { if (it.ehCampoDeSenha) temSenha = true }
        if (temSenha) return ResultadoDaExtracao.TelaSensivel

        val arvore = montar(raiz, null)
        val candidatos = ArrayList<Info>()
        coletarCandidatos(arvore, candidatos)

        val conteineres = ArrayList<Pair<Info, Info>>() // (botão, contêiner)
        for (botao in candidatos) {
            var conteiner = botao
            while (true) {
                val pai = conteiner.pai ?: break
                // O contêiner nunca é a raiz inteira: assim, diálogos e avisos que ficam ao lado
                // do conteúdo continuam fora da publicação e podem ser lidos como avisos.
                if (pai.pai == null || pai.candidatos != 1) break
                conteiner = pai
            }
            conteineres.add(botao to conteiner)
        }

        val publicacoes = ArrayList<PublicacaoExtraida>()
        var semIdentificacao = 0
        for ((botao, conteiner) in conteineres) {
            val texto = textoDaPublicacao(conteiner, botao)
            val id = identificador(texto)
            if (id == null) {
                semIdentificacao++
                continue
            }
            val fracao = if (botao.no.visivelAoUsuario) botao.no.retangulo.fracaoVisivelEm(tela) else 0.0
            val evidencias = evidenciasDoBotao(botao.no, fracao)
            publicacoes.add(
                PublicacaoExtraida(
                    observada = PublicacaoObservada(id, texto, evidencias),
                    botaoCurtir = botao.no,
                    fracaoVisivelDoBotao = fracao,
                    retangulo = conteiner.no.retangulo
                )
            )
        }
        val textosFora = ArrayList<String>()
        coletarTextosForaDosConteineres(arvore, conteineres.map { it.second }.toSet(), textosFora)
        return ResultadoDaExtracao.Extraida(publicacoes.sortedBy { it.retangulo.topo }, textosFora, semIdentificacao)
    }

    private fun montar(no: NoDeInterface, pai: Info?): Info {
        val info = Info(no, pai)
        info.ehCandidato = ehBotaoDeCurtir(no)
        for (filho in no.filhos) info.filhos.add(montar(filho, info))
        info.candidatos = (if (info.ehCandidato) 1 else 0) + info.filhos.sumOf { it.candidatos }
        return info
    }

    private fun coletarCandidatos(info: Info, saida: MutableList<Info>) {
        if (info.ehCandidato) saida.add(info)
        info.filhos.forEach { coletarCandidatos(it, saida) }
    }

    private fun rotulo(no: NoDeInterface): String = Texto.normalizar(no.descricao ?: no.texto ?: "")

    private fun ehBotaoDeCurtir(no: NoDeInterface): Boolean {
        if (!no.clicavel) return false
        val r = rotulo(no)
        if (r.isEmpty()) return false
        if (dicionario.exclusoesNormalizadas.any { Texto.contemFrase(r, it) }) return false
        return dicionario.naoCurtidoNormalizado.any { Texto.contemFrase(r, it) } ||
            dicionario.curtidoNormalizado.any { Texto.contemFrase(r, it) }
    }

    private fun evidenciasDoBotao(botao: NoDeInterface, fracaoVisivel: Double): List<EvidenciaCurtida> {
        val r = rotulo(botao)
        val evidencias = ArrayList<EvidenciaCurtida>()
        val dizCurtido = dicionario.curtidoNormalizado.any { Texto.contemFrase(r, it) }
        val dizNaoCurtido = dicionario.naoCurtidoNormalizado.any { Texto.contemFrase(r, it) }
        if (dizCurtido) {
            evidencias.add(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.JA_CURTIDA, Confianca.de(95)))
        } else if (dizNaoCurtido) {
            evidencias.add(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, Confianca.de(95)))
        }
        if (botao.marcado || botao.selecionado) {
            evidencias.add(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.JA_CURTIDA, Confianca.de(85)))
        }
        if (!botao.habilitado) {
            evidencias.add(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.INDISPONIVEL, Confianca.de(90)))
        }
        if (fracaoVisivel < fracaoMinimaVisivel) {
            evidencias.add(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.INDISPONIVEL, Confianca.de(85)))
        }
        return evidencias
    }

    private fun textoDaPublicacao(conteiner: Info, botao: Info): String {
        val partes = ArrayList<String>()
        fun visitar(info: Info) {
            val no = info.no
            val texto = no.texto
            if (info !== botao && !no.clicavel && !texto.isNullOrBlank()) partes.add(texto.trim())
            info.filhos.forEach { visitar(it) }
        }
        visitar(conteiner)
        return partes.joinToString(" ").take(LIMITE_TEXTO)
    }

    /** Identificador opaco e estável entre rolagens: hash do texto normalizado. Sem texto, não há como identificar. */
    private fun identificador(texto: String): String? {
        val normalizado = Texto.normalizar(texto).take(300)
        if (normalizado.length < TEXTO_MINIMO_PARA_ID) return null
        val hash = MessageDigest.getInstance("SHA-256").digest(normalizado.toByteArray(Charsets.UTF_8))
        return "p-" + hash.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun coletarTextosForaDosConteineres(info: Info, conteineres: Set<Info>, saida: MutableList<String>) {
        if (info in conteineres) return
        info.no.texto?.takeIf { it.isNotBlank() && it.length <= LIMITE_TEXTO_AVISO }?.let { saida.add(it) }
        info.no.descricao?.takeIf { it.isNotBlank() && it.length <= LIMITE_TEXTO_AVISO }?.let { saida.add(it) }
        info.filhos.forEach { coletarTextosForaDosConteineres(it, conteineres, saida) }
    }

    private companion object {
        const val LIMITE_TEXTO = 2_000
        const val LIMITE_TEXTO_AVISO = 300
        const val TEXTO_MINIMO_PARA_ID = 8
    }
}
