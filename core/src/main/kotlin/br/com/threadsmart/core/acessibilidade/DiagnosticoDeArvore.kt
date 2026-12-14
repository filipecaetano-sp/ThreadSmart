package br.com.threadsmart.core.acessibilidade

/**
 * Gera um relatório da estrutura da tela para calibrar os rótulos no aparelho real. Por padrão,
 * textos de publicações são substituídos apenas pelo tamanho; somente rótulos conhecidos de
 * botões clicáveis podem aparecer. Telas com campo de senha nunca são exportadas.
 */
object DiagnosticoDeArvore {
    private val ROTULOS_PUBLICOS = setOf("curtir", "like", "descurtir", "unlike", "curtido", "curtida", "liked", "responder", "reply", "compartilhar", "share", "repostar", "repost", "comentar", "comment")
    private const val LIMITE_NOS = 800

    fun formatar(raiz: NoDeInterface, redigirTextos: Boolean = true): String {
        var sensivel = false
        raiz.percorrer { if (it.ehCampoDeSenha) sensivel = true }
        if (sensivel) return "Diagnóstico indisponível: tela sensível."
        val saida = StringBuilder()
        var contador = 0
        fun visitar(no: NoDeInterface, nivel: Int) {
            if (contador >= LIMITE_NOS) return
            contador++
            saida.append("  ".repeat(nivel))
            saida.append(no.classe?.substringAfterLast('.') ?: "?")
            no.idRecurso?.let { saida.append(" id=").append(it.substringAfterLast('/')) }
            no.descricao?.let { saida.append(" desc=").append(mostrar(it, redigirTextos, no.clicavel)) }
            no.texto?.let { saida.append(" texto=").append(mostrar(it, redigirTextos, no.clicavel)) }
            val r = no.retangulo
            saida.append(" [").append(r.esquerda).append(',').append(r.topo).append(',')
                .append(r.direita).append(',').append(r.base).append(']')
            if (no.clicavel) saida.append(" clicavel")
            if (!no.habilitado) saida.append(" desabilitado")
            if (no.selecionado) saida.append(" selecionado")
            if (no.marcado) saida.append(" marcado")
            saida.append('\n')
            no.filhos.forEach { visitar(it, nivel + 1) }
        }
        visitar(raiz, 0)
        if (contador >= LIMITE_NOS) saida.append("... (truncado em $LIMITE_NOS nós)\n")
        return saida.toString()
    }

    private fun mostrar(texto: String, redigir: Boolean, clicavel: Boolean): String =
        if (!redigir || (clicavel && texto.trim().lowercase() in ROTULOS_PUBLICOS)) "\"$texto\"" else "<${texto.length} caracteres>"
}
