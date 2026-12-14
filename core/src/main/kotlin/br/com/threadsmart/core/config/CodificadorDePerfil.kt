package br.com.threadsmart.core.config

import br.com.threadsmart.core.inteligencia.CategoriaInteresse

/**
 * Converte categorias de interesse para texto simples e de volta, para guardá-las no DataStore
 * sem depender de bibliotecas de serialização. Formato: `nome|prioritaria|palavra;palavra`.
 * Os caracteres `\`, `|` e `;` são escapados com `\`.
 */
object CodificadorDePerfil {
    private const val ESCAPE = '\\'

    fun codificar(categoria: CategoriaInteresse): String {
        val palavras = categoria.palavrasChave.sorted().joinToString(";") { escapar(it) }
        return listOf(escapar(categoria.nome), if (categoria.prioritaria) "1" else "0", palavras).joinToString("|")
    }

    /** Retorna null se a linha estiver malformada, para que dados corrompidos não derrubem o aplicativo. */
    fun decodificar(linha: String): CategoriaInteresse? {
        val partes = dividir(linha, '|')
        if (partes.size != 3) return null
        val nome = desescapar(partes[0])
        if (nome.isBlank()) return null
        val prioritaria = when (partes[1]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val palavras = if (partes[2].isEmpty()) emptySet() else dividir(partes[2], ';').map { desescapar(it) }.toSet()
        return CategoriaInteresse(nome, palavras, prioritaria)
    }

    private fun escapar(texto: String): String = buildString {
        for (c in texto) {
            if (c == ESCAPE || c == '|' || c == ';') append(ESCAPE)
            append(c)
        }
    }

    private fun desescapar(texto: String): String = buildString {
        var proximoEscapado = false
        for (c in texto) {
            if (!proximoEscapado && c == ESCAPE) {
                proximoEscapado = true
            } else {
                append(c)
                proximoEscapado = false
            }
        }
    }

    private fun dividir(texto: String, separador: Char): List<String> {
        val partes = ArrayList<String>()
        val atual = StringBuilder()
        var proximoEscapado = false
        for (c in texto) {
            when {
                proximoEscapado -> {
                    atual.append(c)
                    proximoEscapado = false
                }
                c == ESCAPE -> {
                    atual.append(c)
                    proximoEscapado = true
                }
                c == separador -> {
                    partes.add(atual.toString())
                    atual.setLength(0)
                }
                else -> atual.append(c)
            }
        }
        partes.add(atual.toString())
        return partes
    }
}
