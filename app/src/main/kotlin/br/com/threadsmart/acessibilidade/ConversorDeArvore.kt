package br.com.threadsmart.acessibilidade

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import br.com.threadsmart.core.acessibilidade.NoDeInterface
import br.com.threadsmart.core.acessibilidade.RetanguloDeTela
import java.util.IdentityHashMap

/** Cópia da árvore para o núcleo, mais o vínculo de cada cópia com o nó real (necessário para clicar). */
internal class Conversao(
    val raiz: NoDeInterface,
    val originais: IdentityHashMap<NoDeInterface, AccessibilityNodeInfo>
)

internal object ConversorDeArvore {
    private const val PROFUNDIDADE_MAXIMA = 40
    private const val NOS_MAXIMOS = 800
    private const val TEXTO_MAXIMO = 2_000

    fun converter(raiz: AccessibilityNodeInfo): Conversao {
        val originais = IdentityHashMap<NoDeInterface, AccessibilityNodeInfo>()
        var contador = 0

        fun visitar(no: AccessibilityNodeInfo, nivel: Int): NoDeInterface {
            contador++
            val filhos = ArrayList<NoDeInterface>()
            if (!no.isPassword && nivel < PROFUNDIDADE_MAXIMA) {
                for (i in 0 until no.childCount) {
                    if (contador >= NOS_MAXIMOS) break
                    val filho = no.getChild(i) ?: continue
                    filhos.add(visitar(filho, nivel + 1))
                }
            }
            val limites = Rect()
            no.getBoundsInScreen(limites)
            val convertido = NoDeInterface(
                pacote = no.packageName?.toString(),
                classe = no.className?.toString(),
                idRecurso = no.viewIdResourceName,
                texto = if (no.isPassword) null else no.text?.toString()?.take(TEXTO_MAXIMO),
                descricao = if (no.isPassword) null else no.contentDescription?.toString()?.take(TEXTO_MAXIMO),
                retangulo = RetanguloDeTela(limites.left, limites.top, limites.right, limites.bottom),
                clicavel = no.isClickable,
                habilitado = no.isEnabled,
                selecionado = no.isSelected,
                marcado = no.isChecked,
                ehCampoDeSenha = no.isPassword,
                filhos = filhos,
                visivelAoUsuario = no.isVisibleToUser
            )
            originais[convertido] = no
            return convertido
        }

        return Conversao(visitar(raiz, 0), originais)
    }
}
