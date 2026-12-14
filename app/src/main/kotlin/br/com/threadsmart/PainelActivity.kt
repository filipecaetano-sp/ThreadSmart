package br.com.threadsmart

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import br.com.threadsmart.acessibilidade.ServicoDoThreadSmart
import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.estatisticas.AgregadorDeEstatisticas
import br.com.threadsmart.core.estatisticas.PeriodoDoGrafico
import br.com.threadsmart.core.modelo.Confianca
import br.com.threadsmart.core.modelo.EstadoCurtida
import br.com.threadsmart.core.modelo.EvidenciaCurtida
import br.com.threadsmart.core.modelo.FonteEvidencia
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Painel local. Não inicia sessões, não toca na tela de terceiros e não envia dados. */
class PainelActivity : Activity() {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var leitura: Job? = null
    private lateinit var container: ContainerDoApp
    private lateinit var conteudo: LinearLayout
    private lateinit var rolagem: ScrollView
    private lateinit var abas: LinearLayout
    private var selecionada = 0
    private var periodo = PeriodoDoGrafico.SEMANAL
    private val nomes = listOf("Início", "Estatísticas", "Histórico", "Configurações", "Diagnóstico", "Laboratório", "Privacidade")
    private val fundo = Color.rgb(16, 15, 21)
    private val cartao = Color.rgb(32, 29, 42)
    private val destaque = Color.rgb(187, 160, 255)
    private val secundario = Color.rgb(185, 180, 198)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = ContainerDoApp.obter(this)
        selecionada = savedInstanceState?.getInt("aba", 0)?.coerceIn(nomes.indices) ?: 0
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(fundo)
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bordas = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    v.setPadding(bordas.left, bordas.top, bordas.right, bordas.bottom)
                } else {
                    v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        raiz.addView(texto("ThreadSmart", 28f, Color.WHITE, true).apply { setPadding(dp(18), dp(16), dp(18), 0) })
        raiz.addView(texto("Revisão consciente • Dados locais", 14f, secundario).apply { setPadding(dp(18), 0, dp(18), dp(12)) })
        abas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), 0, dp(10), dp(8)) }
        raiz.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(abas) })
        conteudo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(24)) }
        rolagem = ScrollView(this).apply { addView(conteudo) }
        raiz.addView(rolagem, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(raiz)
    }

    override fun onResume() { super.onResume(); mostrar(selecionada) }
    override fun onSaveInstanceState(outState: Bundle) { outState.putInt("aba", selecionada); super.onSaveInstanceState(outState) }
    override fun onDestroy() { escopo.cancel(); super.onDestroy() }

    private fun mostrar(indice: Int) {
        leitura?.cancel()
        selecionada = indice
        abas.removeAllViews()
        nomes.forEachIndexed { i, nome ->
            abas.addView(botao(nome, i == indice) { mostrar(i) })
        }
        conteudo.removeAllViews()
        rolagem.scrollTo(0, 0)
        when (indice) {
            0 -> {
                titulo("Visão geral")
                bloco("Consentimento", if (container.consentimentoAceito) "Aceito" else "Pendente — configure antes de iniciar")
                bloco("Serviço", if (ServicoDoThreadSmart.instancia != null) "Conectado" else "Desconectado")
                bloco("Restrições", if (container.restricaoPendente) "Atenção: verifique sua conta pelos canais oficiais antes de retomar." else "Nenhum alerta pendente registrado pelo assistente. Isso não é garantia de que a conta está sem restrições.")
                acao("Reabrir painel flutuante") {
                    val servico = ServicoDoThreadSmart.instancia
                    if (servico == null || !servico.reabrirPainel()) {
                        Toast.makeText(this, "Aceite o aviso e ative a acessibilidade nas configurações.", Toast.LENGTH_LONG).show()
                        abrirConfiguracoes()
                    } else {
                        Toast.makeText(this, "Painel reaberto. Nenhuma sessão iniciada.", Toast.LENGTH_SHORT).show()
                    }
                }
                acao("Abrir configurações") { abrirConfiguracoes() }
                carregar(0) { eventos ->
                    val r = AgregadorDeEstatisticas().resumir(eventos)
                    bloco("Hoje", "${r.publicacoesAnalisadas} publicações analisadas • ${r.curtidasConfirmadas} curtidas confirmadas")
                    if (eventos.isEmpty()) bloco("Sem registros", "O painel começa vazio. Os números vêm de sessões reais, não de simulações.")
                }
            }
            1 -> {
                titulo("Estatísticas reais")
                val escolhas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                listOf(PeriodoDoGrafico.DIARIO to "Dia", PeriodoDoGrafico.SEMANAL to "7 dias", PeriodoDoGrafico.MENSAL to "30 dias").forEach { (p, rotulo) -> escolhas.addView(botao(rotulo, periodo == p) { periodo = p; mostrar(1) }) }
                conteudo.addView(escolhas)
                carregar(when(periodo) { PeriodoDoGrafico.DIARIO -> 0; PeriodoDoGrafico.SEMANAL -> 6; PeriodoDoGrafico.MENSAL -> 29 }) { eventos ->
                    val a = AgregadorDeEstatisticas()
                    val r = a.resumir(eventos)
                    bloco("Publicações analisadas", r.publicacoesAnalisadas.toString())
                    bloco("Curtidas confirmadas", r.curtidasConfirmadas.toString())
                    bloco("Já curtidas / ignoradas", "${r.publicacoesJaCurtidas} / ${r.publicacoesIgnoradas}")
                    bloco("Sessões concluídas / interrompidas", "${r.sessoesConcluidas} / ${r.sessoesInterrompidas}")
                    bloco("Confiança média", r.confiancaMediaPercentual?.let { "$it%" } ?: "Ainda sem dados")
                    bloco("Alertas / falhas de reconhecimento", "${r.alertasIdentificados} / ${r.errosDeReconhecimento}")
                    titulo("Evolução no período")
                    val serie = a.serie(eventos, periodo, System.currentTimeMillis())
                    val max = serie.maxOfOrNull { it.publicacoesAnalisadas }?.coerceAtLeast(1) ?: 1
                    serie.forEach { p ->
                        conteudo.addView(texto("${p.rotulo}    ${p.publicacoesAnalisadas} analisadas • ${p.curtidasConfirmadas} confirmadas", 13f, secundario))
                        val trilho = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = forma(cartao) }
                        if (p.publicacoesAnalisadas > 0) {
                            val parte = p.publicacoesAnalisadas.toFloat() / max
                            trilho.addView(View(this).apply { background = forma(destaque) }, LinearLayout.LayoutParams(0, dp(7), parte))
                            if (parte < 1f) trilho.addView(View(this), LinearLayout.LayoutParams(0, dp(7), 1f - parte))
                        }
                        conteudo.addView(trilho, LinearLayout.LayoutParams(-1, dp(7)))
                    }
                }
            }
            2 -> {
                titulo("Histórico local")
                bloco("Últimos 30 dias", "Até 100 eventos recentes. Não exibimos texto, nome de usuário ou identificador de publicação.")
                carregar(29) { eventos ->
                    val formato = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault())
                    if (eventos.isEmpty()) bloco("Sem eventos", "Nenhuma atividade registrada neste período.")
                    eventos.asReversed().take(100).forEach { e ->
                        bloco(e.tipo.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }, formato.format(Instant.ofEpochMilli(e.instanteMs)))
                    }
                }
            }
            3 -> { titulo("Configurações"); bloco("Preferências", "Modos de funcionamento, consentimento e permissões continuam na tela original do projeto."); acao("Abrir preferências") { abrirConfiguracoes() } }
            4 -> {
                titulo("Diagnóstico")
                bloco("Android", "Versão ${Build.VERSION.RELEASE} • API ${Build.VERSION.SDK_INT}")
                bloco("Dispositivo", "${Build.MANUFACTURER} ${Build.MODEL}")
                bloco("Serviço", if (ServicoDoThreadSmart.instancia != null) "Conectado" else "Desconectado")
                bloco("Último diagnóstico da sessão", ServicoDoThreadSmart.instancia?.diagnosticoResumido ?: "Nenhuma sessão conectada.")
                bloco("Falhas ao gravar eventos", container.repositorioDeEventos.falhasDeEscrita.toString())
                bloco("Validação", "O reconhecimento real do Threads depende da estrutura disponível na versão instalada. Não considere telas simuladas como teste em aparelho.")
                acao("Atualizar diagnóstico") { mostrar(4) }
            }
            5 -> {
                titulo("Laboratório isolado")
                bloco("Sem conexão com a conta", "Exemplos sintéticos testam apenas o classificador original. Nenhuma ação externa ou registro real é criado.")
                val casos = listOf(
                    "Sem evidências" to emptyList(),
                    "Hipótese visual isolada" to listOf(EvidenciaCurtida(FonteEvidencia.VISUAL, EstadoCurtida.NAO_CURTIDA, Confianca.de(100))),
                    "Conflito entre fontes" to listOf(EvidenciaCurtida(FonteEvidencia.SEMANTICA, EstadoCurtida.NAO_CURTIDA, Confianca.de(95)), EvidenciaCurtida(FonteEvidencia.VISUAL, EstadoCurtida.JA_CURTIDA, Confianca.de(95)))
                )
                casos.forEach { (nome, ev) ->
                    val r = ClassificadorCurtida().classificar(ev)
                    bloco(nome, "${r.estado.name.replace('_', ' ')} • ${r.confianca.percentual}%\n${r.motivo}\nSolicita confirmação: ${if (r.podeSolicitarConfirmacao) "sim" else "não"}")
                }
            }
            6 -> {
                titulo("Privacidade")
                bloco("Processamento local", "O aplicativo não tem permissão de internet. Os registros são mantidos no aparelho e os backups do app são desativados.")
                bloco("Controle pessoal", "Você pode revogar o consentimento e desativar o serviço. A exclusão de histórico não remove uma restrição pendente.")
                acao("Gerenciar ou apagar meus dados") { abrirConfiguracoes() }
            }
        }
    }

    private fun carregar(diasAnteriores: Long, pronto: (List<RegistroEvento>) -> Unit) {
        val status = texto("Carregando registros…", 14f, secundario)
        conteudo.addView(status)
        leitura = escopo.launch {
            try {
                val eventos = withContext(Dispatchers.IO) {
                    val inicio = LocalDate.now().minusDays(diasAnteriores).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    container.repositorioDeEventos.listar(inicio, System.currentTimeMillis() + 1).filter { it.origem == OrigemDados.REAL }
                }
                conteudo.removeView(status)
                pronto(eventos)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status.text = "Não foi possível carregar o histórico. Toque na aba novamente para tentar." }
        }
    }

    private fun abrirConfiguracoes() { startActivity(Intent(this, MainActivity::class.java)) }
    private fun titulo(t: String) { conteudo.addView(texto(t, 21f, Color.WHITE, true).apply { setPadding(0, dp(12), 0, dp(12)) }) }
    private fun bloco(t: String, descricao: String) {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = forma(cartao); setPadding(dp(15), dp(12), dp(15), dp(12))
            addView(texto(t, 13f, destaque, true)); addView(texto(descricao, 16f, Color.WHITE))
        }
        conteudo.addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }
    private fun acao(t: String, acao: () -> Unit) { conteudo.addView(botao(t, true, acao), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }) }
    private fun botao(t: String, ativo: Boolean, acao: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 14f; setTextColor(if (ativo) fundo else Color.WHITE)
        background = forma(if (ativo) destaque else cartao); minWidth = dp(65); minimumHeight = dp(48); setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { acao() }
    }
    private fun texto(t: String, tamanho: Float, cor: Int, negrito: Boolean = false) = TextView(this).apply {
        text = t; textSize = tamanho; setTextColor(cor); if (negrito) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(4), 0, dp(5))
    }
    private fun forma(cor: Int) = GradientDrawable().apply { setColor(cor); cornerRadius = dp(14).toFloat() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
}
