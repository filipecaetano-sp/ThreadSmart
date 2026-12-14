package br.com.threadsmart

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.WindowInsets
import kotlinx.coroutines.CancellationException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import br.com.threadsmart.acessibilidade.ServicoDoThreadSmart
import br.com.threadsmart.core.config.ConfiguracoesApp
import br.com.threadsmart.core.config.ModoDeFuncionamento
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tela de configuração e consentimento original, acessível pelo painel.
 * Preserva as opções de funcionamento e as interações individuais.
 */
class MainActivity : Activity() {

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var container: ContainerDoApp
    private lateinit var statusDoServico: TextView
    private lateinit var configuracoesAtuais: ConfiguracoesApp
    private val controles = ArrayList<View>()
    private var atualizandoTela = false
    private var configuracoesCarregadas = false
    private lateinit var consentimentoCheck: CheckBox
    private lateinit var aceitarConsentimento: Button

    private lateinit var chaveToque: Switch
    private lateinit var chaveNavegacao: Switch
    private lateinit var grupoDeModos: RadioGroup

    private val modosDisponiveis = listOf(
        ModoDeFuncionamento.OBSERVADOR to "Observador: só analisa e informa",
        ModoDeFuncionamento.INTELIGENTE to "Inteligente: sugere publicações relevantes",
        ModoDeFuncionamento.REVISAO_RAPIDA to "Revisão rápida: uma publicação por vez",
        ModoDeFuncionamento.PERSONALIZADO to "Personalizado: filtros e limites seus"
    )

    override fun onCreate(estadoSalvo: Bundle?) {
        super.onCreate(estadoSalvo)
        container = ContainerDoApp.obter(this)
        configuracoesAtuais = ConfiguracoesApp()
        window.decorView.setBackgroundColor(Color.BLACK)
        setContentView(construirTela())
        escopo.launch {
            try {
                configuracoesAtuais = container.repositorioDeConfiguracoes.configuracoes.first()
                configuracoesCarregadas = true
                mostrarConfiguracoes()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(this@MainActivity, "Não foi possível carregar as configurações.", Toast.LENGTH_LONG).show() }
            atualizarControles()
        }
    }

    override fun onResume() {
        super.onResume()
        atualizarStatusDoServico()
        atualizarControles()
    }

    override fun onDestroy() {
        escopo.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ construção da tela

    private fun construirTela(): View {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(32))
        }
        coluna.addView(texto("ThreadSmart", 26f, Color.WHITE))
        coluna.addView(texto("Assistente de revisão de publicações do Threads", 14f, Color.LTGRAY))
        coluna.addView(botao("Abrir painel e estatísticas") { startActivity(Intent(this, PainelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish() })

        coluna.addView(secao("Aviso de uso (leia com atenção)"))
        coluna.addView(texto(AVISO, 13f, Color.WHITE))
        val entendi = CheckBox(this).apply { text = "Li e entendi o aviso acima"; setTextColor(Color.WHITE) }
        val aceitar = botao("Aceitar e continuar") {
            container.consentimentoAceito = true
            entendi.isChecked = true
            atualizarControles()
            Toast.makeText(this, "Aviso aceito.", Toast.LENGTH_SHORT).show()
        }
        entendi.setOnCheckedChangeListener { _, marcado -> aceitar.isEnabled = marcado && !container.consentimentoAceito }
        consentimentoCheck = entendi
        aceitarConsentimento = aceitar
        entendi.isChecked = container.consentimentoAceito
        aceitar.isEnabled = false
        coluna.addView(entendi)
        coluna.addView(aceitar)

        coluna.addView(secao("Ativação (POCO / HyperOS)"))
        statusDoServico = texto("", 14f, Color.WHITE)
        coluna.addView(statusDoServico)
        coluna.addView(texto(PASSO_A_PASSO, 13f, Color.LTGRAY))
        coluna.addView(controle(botao("1. Informações do app (configurações restritas)") { abrirInformacoesDoApp() }))
        coluna.addView(controle(botao("2. Configurações de acessibilidade") { abrir(Settings.ACTION_ACCESSIBILITY_SETTINGS) }))
        coluna.addView(controle(botao("3. Ajustes de bateria") { abrir(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }))
        coluna.addView(controle(botao("Permitir notificações de alerta") { pedirPermissaoDeNotificacao() }))

        coluna.addView(secao("Modo de funcionamento"))
        grupoDeModos = RadioGroup(this)
        modosDisponiveis.forEachIndexed { indice, (_, rotulo) ->
            grupoDeModos.addView(RadioButton(this).apply { id = 1000 + indice; text = rotulo; setTextColor(Color.WHITE) })
        }
        grupoDeModos.setOnCheckedChangeListener { _, id ->
            if (atualizandoTela) return@setOnCheckedChangeListener
            val modo = modosDisponiveis.getOrNull(id - 1000)?.first ?: return@setOnCheckedChangeListener
            salvar(configuracoesAtuais.copy(sessao = configuracoesAtuais.sessao.copy(modo = modo)))
        }
        coluna.addView(controle(grupoDeModos))

        coluna.addView(secao("Interações opcionais (desligadas por padrão)"))
        coluna.addView(texto("Com tudo desligado, o aplicativo só orienta: você toca no coração e rola a tela.", 13f, Color.LTGRAY))
        chaveToque = Switch(this).apply { text = "Toque assistido: o app toca no coração após a sua confirmação"; setTextColor(Color.WHITE) }
        chaveToque.setOnCheckedChangeListener { _, ligado ->
            if (!atualizandoTela) salvar(configuracoesAtuais.copy(toqueAssistido = ligado))
        }
        chaveNavegacao = Switch(this).apply { text = "Navegação assistida: o app rola e atualiza o feed"; setTextColor(Color.WHITE) }
        chaveNavegacao.setOnCheckedChangeListener { _, ligado ->
            if (!atualizandoTela) salvar(configuracoesAtuais.copy(navegacaoAssistida = ligado))
        }
        coluna.addView(controle(chaveToque))
        coluna.addView(controle(chaveNavegacao))

        coluna.addView(secao("Dados locais"))
        coluna.addView(botao("Apagar todos os dados locais") { confirmarExclusao() })

        return ScrollView(this).apply {
            addView(coluna)
            setOnApplyWindowInsetsListener { vista, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bordas = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    vista.setPadding(bordas.left, bordas.top, bordas.right, bordas.bottom)
                } else {
                    vista.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }
    }

    // ------------------------------------------------------------------ comportamento

    private fun mostrarConfiguracoes() {
        atualizandoTela = true
        val indice = modosDisponiveis.indexOfFirst { it.first == configuracoesAtuais.sessao.modo }
        if (indice >= 0) grupoDeModos.check(1000 + indice) else grupoDeModos.clearCheck()
        chaveToque.isChecked = configuracoesAtuais.toqueAssistido
        chaveNavegacao.isChecked = configuracoesAtuais.navegacaoAssistida
        atualizandoTela = false
    }

    private fun salvar(novas: ConfiguracoesApp) {
        configuracoesAtuais = novas
        escopo.launch {
            try { container.repositorioDeConfiguracoes.salvar(novas) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(this@MainActivity, "Não foi possível salvar as configurações.", Toast.LENGTH_LONG).show() }
        }
    }

    private fun atualizarControles() {
        val aceito = container.consentimentoAceito
        val liberado = aceito && configuracoesCarregadas
        consentimentoCheck.isChecked = aceito
        consentimentoCheck.isEnabled = !aceito
        aceitarConsentimento.isEnabled = !aceito && consentimentoCheck.isChecked
        controles.forEach { it.alpha = if (liberado) 1f else 0.4f; it.isEnabled = liberado }
        chaveToque.isEnabled = liberado
        chaveNavegacao.isEnabled = liberado
        for (i in 0 until grupoDeModos.childCount) grupoDeModos.getChildAt(i).isEnabled = liberado
    }

    private fun atualizarStatusDoServico() {
        val ativos = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val nosso = ComponentName(this, ServicoDoThreadSmart::class.java).flattenToString()
        val ligado = ativos.split(':').any { it.equals(nosso, ignoreCase = true) }
        statusDoServico.text = if (ligado) {
            "Serviço de acessibilidade: ATIVO"
        } else {
            "Serviço de acessibilidade: inativo (siga os passos abaixo)"
        }
        statusDoServico.setTextColor(if (ligado) Color.rgb(102, 187, 106) else Color.rgb(255, 167, 38))
    }

    private fun abrir(acao: String) {
        try {
            startActivity(Intent(acao))
        } catch (_: RuntimeException) {
            Toast.makeText(this, "Não foi possível abrir esta tela de ajustes.", Toast.LENGTH_LONG).show()
        }
    }

    private fun abrirInformacoesDoApp() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (_: RuntimeException) {
            Toast.makeText(this, "Não foi possível abrir as informações do app.", Toast.LENGTH_LONG).show()
        }
    }

    private fun pedirPermissaoDeNotificacao() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), CODIGO_NOTIFICACAO)
        } else {
            Toast.makeText(this, "Neste Android, as notificações já estão liberadas.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmarExclusao() {
        AlertDialog.Builder(this)
            .setTitle("Apagar todos os dados locais?")
            .setMessage("O histórico, as estatísticas e as configurações serão apagados e o aviso de uso precisará ser aceito de novo.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Apagar") { _, _ ->
                escopo.launch {
                    container.esquecerConsentimento()
                    ServicoDoThreadSmart.instancia?.revogarConsentimento()
                    atualizarControles()
                    try {
                        withContext(Dispatchers.IO) { container.repositorioDeEventos.apagarTudo() }
                        container.repositorioDeConfiguracoes.restaurarPadroes()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        Toast.makeText(this@MainActivity, "Não foi possível apagar todos os dados. Tente novamente.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    configuracoesAtuais = ConfiguracoesApp()
                    mostrarConfiguracoes()
                    atualizarControles()
                    Toast.makeText(this@MainActivity, "Dados locais apagados.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    // ------------------------------------------------------------------ auxiliares de tela

    private fun dp(valor: Int): Int = (valor * resources.displayMetrics.density).toInt()

    private fun texto(conteudo: String, tamanho: Float, cor: Int) = TextView(this).apply {
        text = conteudo
        textSize = tamanho
        setTextColor(cor)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun secao(titulo: String) = texto(titulo, 17f, Color.rgb(188, 163, 255)).apply { setPadding(0, dp(24), 0, dp(6)) }

    private fun botao(rotulo: String, aoClicar: () -> Unit) = Button(this).apply {
        text = rotulo
        isAllCaps = false
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = GradientDrawable().apply { setColor(Color.rgb(41, 36, 52)); cornerRadius = dp(12).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6); bottomMargin = dp(4) }
        setOnClickListener { aoClicar() }
    }

    private fun <T : View> controle(vista: T): T {
        controles.add(vista)
        return vista
    }

    private companion object {
        const val CODIGO_NOTIFICACAO = 7

        const val AVISO = "• O ThreadSmart usa o Serviço de Acessibilidade do Android para ler a tela do Threads. " +
            "Ele só lê o aplicativo Threads, e somente enquanto você mantém uma sessão ativa. Telas de outros " +
            "aplicativos e campos de senha nunca são lidos.\n\n" +
            "• Todo o processamento acontece no aparelho. Nenhum texto, captura de tela ou dado pessoal é enviado " +
            "para fora. O texto das publicações nunca é salvo.\n\n" +
            "• Curtidas só acontecem com a sua confirmação, uma a uma. Por padrão, quem toca no coração e rola a " +
            "tela é você; o toque e a rolagem pelo aplicativo são opcionais e ficam desligados.\n\n" +
            "• RISCO PARA A SUA CONTA: os Termos da Meta proíbem o uso de meios automatizados para acessar seus " +
            "serviços, e a Meta pode restringir contas. Os limites de sessão reduzem o uso excessivo, mas não " +
            "garantem proteção. O uso é por sua conta e risco.\n\n" +
            "• Este aplicativo é para instalação manual: não é uma ferramenta de acessibilidade para pessoas com " +
            "deficiência e não segue as regras para distribuição na Google Play."

        const val PASSO_A_PASSO = "1) Abra as informações do app, toque no menu ⋮ e escolha \"Permitir configurações " +
            "restritas\" (Android 13 ou superior).\n" +
            "2) Em Acessibilidade > Apps instalados, ative o ThreadSmart.\n" +
            "3) Em Bateria, deixe o ThreadSmart como \"Sem restrições\", ative o início automático nas permissões " +
            "do app e trave o app na tela de recentes. Sem isso, o HyperOS pode desligar o serviço."
    }
}
