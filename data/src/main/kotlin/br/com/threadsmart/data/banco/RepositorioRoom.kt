package br.com.threadsmart.data.banco

import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.armazenamento.RepositorioDeEventos
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Implementação do histórico com Room. Todas as operações passam por uma única thread própria:
 * - as escritas são enfileiradas e não bloqueiam quem chama (o assistente roda no serviço de
 *   acessibilidade, na thread principal) e a ordem dos eventos é preservada;
 * - as leituras entram na mesma fila, então sempre enxergam as escritas anteriores. Por bloquearem
 *   até terminar, devem ser chamadas fora da thread principal.
 */
class RepositorioRoom(
    private val dao: EventoDao,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { tarefa ->
        Thread(tarefa, "threadsmart-banco").apply { isDaemon = true }
    }
) : RepositorioDeEventos {

    private val falhas = AtomicInteger(0)

    /** Escritas que falharam (por exemplo, disco cheio). Útil na aba de diagnóstico. */
    val falhasDeEscrita: Int get() = falhas.get()

    override fun inserir(evento: RegistroEvento) {
        try {
            executor.execute {
                try {
                    dao.inserir(evento.paraEntidade())
                } catch (_: Exception) {
                    falhas.incrementAndGet()
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            falhas.incrementAndGet()
        }
    }

    override fun listar(desdeMs: Long, ateMs: Long): List<RegistroEvento> =
        naFila { dao.listar(desdeMs, ateMs).mapNotNull { it.paraRegistro() } }

    override fun contar(): Int = naFila { dao.contar() }

    override fun apagarAntesDe(instanteMs: Long): Int = naFila { dao.apagarAntesDe(instanteMs) }

    override fun apagarTudo() {
        naFila { dao.apagarTudo() }
    }

    /** Encerra a thread do banco. O banco em si deve ser fechado por quem o criou. */
    fun fechar() {
        executor.shutdown()
    }

    private fun <T> naFila(bloco: () -> T): T = executor.submit(Callable { bloco() }).get()
}
