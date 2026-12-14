package br.com.threadsmart.core.armazenamento

enum class TipoEvento {
    SESSAO_INICIADA,
    SESSAO_CONCLUIDA,
    SESSAO_INTERROMPIDA,
    PUBLICACAO_ANALISADA,
    JA_CURTIDA,
    PUBLICACAO_REPETIDA,
    PUBLICACAO_IGNORADA,
    CURTIDA_CONFIRMADA,
    ERRO_DE_RECONHECIMENTO,
    FALHA_NA_ACAO,
    ALERTA_DE_RESTRICAO,
    INTERRUPCAO_EXTERNA
}

/** Eventos do modo laboratório nunca se misturam com os dados reais nas estatísticas. */
enum class OrigemDados { REAL, LABORATORIO }

/**
 * Um fato registrado localmente. Por privacidade, o texto das publicações NUNCA é guardado:
 * apenas um identificador opaco (calculado pela camada de acessibilidade), números e a
 * categoria correspondente.
 */
data class RegistroEvento(
    val id: Long = 0,
    val tipo: TipoEvento,
    val instanteMs: Long,
    val sessaoId: String?,
    val origem: OrigemDados = OrigemDados.REAL,
    val publicacaoId: String? = null,
    val confianca: Int? = null,
    val relevancia: Int? = null,
    val categoria: String? = null,
    val detalhe: String? = null
)

/**
 * Porta de armazenamento do histórico. A implementação com Room fica no módulo Android;
 * a versão em memória serve aos testes e ao modo laboratório.
 *
 * As escritas não devem bloquear a thread chamadora (a implementação Room as enfileira
 * em uma thread própria, preservando a ordem). As leituras podem bloquear e devem ser
 * feitas fora da thread principal.
 */
interface RepositorioDeEventos {
    fun inserir(evento: RegistroEvento)

    /** Eventos com instante em [desdeMs, ateMs), em ordem cronológica. */
    fun listar(desdeMs: Long, ateMs: Long): List<RegistroEvento>

    fun contar(): Int

    /** Retorna quantos registros foram removidos. */
    fun apagarAntesDe(instanteMs: Long): Int

    fun apagarTudo()
}

class RepositorioEmMemoria : RepositorioDeEventos {
    private val eventos = ArrayList<RegistroEvento>()
    private var proximoId = 1L

    @Synchronized
    override fun inserir(evento: RegistroEvento) {
        eventos.add(evento.copy(id = proximoId++))
    }

    @Synchronized
    override fun listar(desdeMs: Long, ateMs: Long): List<RegistroEvento> =
        eventos.filter { it.instanteMs in desdeMs until ateMs }.sortedWith(compareBy({ it.instanteMs }, { it.id }))

    @Synchronized
    override fun contar(): Int = eventos.size

    @Synchronized
    override fun apagarAntesDe(instanteMs: Long): Int {
        val antes = eventos.size
        eventos.removeAll { it.instanteMs < instanteMs }
        return antes - eventos.size
    }

    @Synchronized
    override fun apagarTudo() {
        eventos.clear()
    }
}
