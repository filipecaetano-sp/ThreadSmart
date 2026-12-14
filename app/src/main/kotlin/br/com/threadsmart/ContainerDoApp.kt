package br.com.threadsmart

import android.content.Context
import br.com.threadsmart.core.config.ConfiguracoesApp
import br.com.threadsmart.core.estatisticas.AgregadorDeEstatisticas
import br.com.threadsmart.core.inteligencia.ClassificadorRelevancia
import br.com.threadsmart.core.navegacao.MaquinaDeEstados
import br.com.threadsmart.core.protecao.AccountGuardian
import br.com.threadsmart.core.protecao.DetectorRestricoes
import br.com.threadsmart.core.protecao.RelogioDoSistema
import br.com.threadsmart.core.reconhecimento.ClassificadorCurtida
import br.com.threadsmart.core.sessao.GerenciadorDeSessao
import br.com.threadsmart.data.banco.BancoDeDados
import br.com.threadsmart.data.banco.RepositorioRoom
import br.com.threadsmart.data.configuracao.RepositorioDeConfiguracoes
import java.time.LocalDate
import java.time.ZoneId

/** Ponto único de montagem das dependências do aplicativo (sem framework de injeção, para manter leve). */
class ContainerDoApp private constructor(contexto: Context) {
    private val banco = BancoDeDados.criar(contexto)
    val repositorioDeEventos = RepositorioRoom(banco.eventoDao())
    val repositorioDeConfiguracoes = RepositorioDeConfiguracoes(contexto)
    private val preferencias = contexto.getSharedPreferences(ARQUIVO_PREFERENCIAS, Context.MODE_PRIVATE)

    var painelOculto: Boolean
        get() = preferencias.getBoolean("painel_oculto", false)
        set(valor) = preferencias.edit().putBoolean("painel_oculto", valor).apply()

    var consentimentoAceito: Boolean
        get() = preferencias.getBoolean(CHAVE_CONSENTIMENTO, false)
        set(valor) = preferencias.edit().putBoolean(CHAVE_CONSENTIMENTO, valor).apply()

    /** Verdadeiro se uma restrição foi detectada e a conta ainda não foi verificada pelo usuário. */
    var restricaoPendente: Boolean
        get() = preferencias.getBoolean(CHAVE_RESTRICAO, false)
        set(valor) = preferencias.edit().putBoolean(CHAVE_RESTRICAO, valor).apply()

    /**
     * Esquecer o consentimento faz parte da exclusão dos dados locais. A marca de restrição pendente é
     * mantida de propósito: é uma trava de segurança, não um dado pessoal.
     */
    fun esquecerConsentimento() {
        consentimentoAceito = false
    }

    /** Lê o histórico do dia no banco: deve ser chamado fora da thread principal. */
    fun criarGerenciador(configuracoes: ConfiguracoesApp): GerenciadorDeSessao {
        val guardian = AccountGuardian(configuracoes.guardian, RelogioDoSistema)
        val zona = ZoneId.systemDefault()
        val inicioDoDia = LocalDate.now(zona).atStartOfDay(zona).toInstant().toEpochMilli()
        val resumo = AgregadorDeEstatisticas(zona).resumir(repositorioDeEventos.listar(inicioDoDia, Long.MAX_VALUE))
        guardian.restaurarContadoresDoDia(resumo.publicacoesAnalisadas, resumo.tempoDeUtilizacaoMs)
        return GerenciadorDeSessao(
            guardian = guardian,
            maquina = MaquinaDeEstados(),
            classificadorCurtida = ClassificadorCurtida(configuracoes.reconhecimento),
            relevancia = ClassificadorRelevancia(configuracoes.perfil),
            detectorRestricoes = DetectorRestricoes(),
            repositorio = repositorioDeEventos
        )
    }

    companion object {
        private const val ARQUIVO_PREFERENCIAS = "threadsmart"
        private const val CHAVE_CONSENTIMENTO = "consentimento_aceito"
        private const val CHAVE_RESTRICAO = "restricao_pendente"

        @Volatile
        private var instancia: ContainerDoApp? = null

        fun obter(contexto: Context): ContainerDoApp =
            instancia ?: synchronized(this) {
                instancia ?: ContainerDoApp(contexto.applicationContext).also { instancia = it }
            }
    }
}
