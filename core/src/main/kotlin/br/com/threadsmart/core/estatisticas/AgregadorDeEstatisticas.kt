package br.com.threadsmart.core.estatisticas

import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.armazenamento.TipoEvento
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

data class CategoriaContada(val nome: String, val ocorrencias: Int)

data class ResumoEstatisticas(
    val publicacoesAnalisadas: Int,
    val publicacoesJaCurtidas: Int,
    val curtidasConfirmadas: Int,
    val publicacoesIgnoradas: Int,
    val publicacoesRepetidas: Int,
    val errosDeReconhecimento: Int,
    val tempoDeUtilizacaoMs: Long,
    val sessoesConcluidas: Int,
    val sessoesInterrompidas: Int,
    val alertasIdentificados: Int,
    /** Média da confiança das análises; nula quando ainda não há dados (nunca um número inventado). */
    val confiancaMediaPercentual: Int?,
    val categoriasMaisRelevantes: List<CategoriaContada>
)

enum class PeriodoDoGrafico { DIARIO, SEMANAL, MENSAL }

data class PontoDoGrafico(
    val inicioMs: Long,
    val rotulo: String,
    val publicacoesAnalisadas: Int,
    val curtidasConfirmadas: Int
)

/**
 * Calcula os indicadores exclusivamente a partir dos eventos registrados. Sem eventos, todos os
 * números são zero (ou nulos): não existe nenhum dado fictício.
 */
class AgregadorDeEstatisticas(private val zona: ZoneId = ZoneId.systemDefault()) {

    fun resumir(eventos: List<RegistroEvento>, origem: OrigemDados = OrigemDados.REAL): ResumoEstatisticas {
        val doOrigem = eventos.filter { it.origem == origem }
        fun contar(tipo: TipoEvento) = doOrigem.count { it.tipo == tipo }

        val analisadas = doOrigem.filter { it.tipo == TipoEvento.PUBLICACAO_ANALISADA }
        val confiancas = analisadas.mapNotNull { it.confianca }
        val categorias = analisadas.mapNotNull { it.categoria }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(LIMITE_CATEGORIAS)
            .map { CategoriaContada(it.key, it.value) }

        return ResumoEstatisticas(
            publicacoesAnalisadas = analisadas.size,
            publicacoesJaCurtidas = contar(TipoEvento.JA_CURTIDA),
            curtidasConfirmadas = contar(TipoEvento.CURTIDA_CONFIRMADA),
            publicacoesIgnoradas = contar(TipoEvento.PUBLICACAO_IGNORADA),
            publicacoesRepetidas = contar(TipoEvento.PUBLICACAO_REPETIDA),
            errosDeReconhecimento = contar(TipoEvento.ERRO_DE_RECONHECIMENTO),
            tempoDeUtilizacaoMs = tempoDeUtilizacao(doOrigem),
            sessoesConcluidas = contar(TipoEvento.SESSAO_CONCLUIDA),
            sessoesInterrompidas = contar(TipoEvento.SESSAO_INTERROMPIDA),
            alertasIdentificados = contar(TipoEvento.ALERTA_DE_RESTRICAO),
            confiancaMediaPercentual = if (confiancas.isEmpty()) null else confiancas.average().roundToInt(),
            categoriasMaisRelevantes = categorias
        )
    }

    /**
     * Série para os gráficos. Diário: 24 horas do dia de [referenciaMs]; semanal: 7 dias terminando
     * nesse dia; mensal: 30 dias terminando nesse dia. Os dias seguem o fuso configurado.
     */
    fun serie(
        eventos: List<RegistroEvento>,
        periodo: PeriodoDoGrafico,
        referenciaMs: Long,
        origem: OrigemDados = OrigemDados.REAL
    ): List<PontoDoGrafico> {
        val referencia = ZonedDateTime.ofInstant(Instant.ofEpochMilli(referenciaMs), zona)
        val unidade = if (periodo == PeriodoDoGrafico.DIARIO) ChronoUnit.HOURS else ChronoUnit.DAYS
        val quantidade = when (periodo) {
            PeriodoDoGrafico.DIARIO -> 24
            PeriodoDoGrafico.SEMANAL -> 7
            PeriodoDoGrafico.MENSAL -> 30
        }
        val inicioDoUltimo = referencia.truncatedTo(unidade)
        val formato = DateTimeFormatter.ofPattern(if (periodo == PeriodoDoGrafico.DIARIO) "HH'h'" else "dd/MM")

        val inicios: List<ZonedDateTime> = if (periodo == PeriodoDoGrafico.DIARIO) {
            val inicioDoDia = referencia.truncatedTo(ChronoUnit.DAYS)
            (0 until quantidade).map { inicioDoDia.plusHours(it.toLong()) }
        } else {
            (quantidade - 1 downTo 0).map { inicioDoUltimo.minus(it.toLong(), unidade) }
        }
        val doOrigem = eventos.filter { it.origem == origem }
        return inicios.map { inicio ->
            val fim = inicio.plus(1, unidade)
            val ini = inicio.toInstant().toEpochMilli()
            val fi = fim.toInstant().toEpochMilli()
            val noIntervalo = doOrigem.filter { it.instanteMs in ini until fi }
            PontoDoGrafico(
                inicioMs = ini,
                rotulo = formato.format(inicio),
                publicacoesAnalisadas = noIntervalo.count { it.tipo == TipoEvento.PUBLICACAO_ANALISADA },
                curtidasConfirmadas = noIntervalo.count { it.tipo == TipoEvento.CURTIDA_CONFIRMADA }
            )
        }
    }

    /** Soma a duração das sessões que têm início e fim registrados. Sessões em aberto não contam. */
    private fun tempoDeUtilizacao(eventos: List<RegistroEvento>): Long {
        val porSessao = eventos.filter { it.sessaoId != null }.groupBy { it.sessaoId }
        var total = 0L
        for ((_, lista) in porSessao) {
            val inicio = lista.filter { it.tipo == TipoEvento.SESSAO_INICIADA }.minOfOrNull { it.instanteMs } ?: continue
            val fim = lista.filter {
                it.tipo == TipoEvento.SESSAO_CONCLUIDA || it.tipo == TipoEvento.SESSAO_INTERROMPIDA
            }.maxOfOrNull { it.instanteMs } ?: continue
            total += (fim - inicio).coerceAtLeast(0L)
        }
        return total
    }

    private companion object {
        const val LIMITE_CATEGORIAS = 5
    }
}
