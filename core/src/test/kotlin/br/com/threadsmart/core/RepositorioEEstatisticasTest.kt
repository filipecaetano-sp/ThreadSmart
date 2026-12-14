package br.com.threadsmart.core

import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.armazenamento.RepositorioEmMemoria
import br.com.threadsmart.core.armazenamento.TipoEvento
import br.com.threadsmart.core.estatisticas.AgregadorDeEstatisticas
import br.com.threadsmart.core.estatisticas.PeriodoDoGrafico
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepositorioEEstatisticasTest {
    private val utc = ZoneId.of("UTC")
    private val agregador = AgregadorDeEstatisticas(utc)

    private fun ms(ano: Int, mes: Int, dia: Int, hora: Int = 0, minuto: Int = 0) =
        ZonedDateTime.of(ano, mes, dia, hora, minuto, 0, 0, utc).toInstant().toEpochMilli()

    private fun ev(
        tipo: TipoEvento,
        instante: Long,
        sessao: String? = "s1",
        origem: OrigemDados = OrigemDados.REAL,
        confianca: Int? = null,
        categoria: String? = null
    ) = RegistroEvento(tipo = tipo, instanteMs = instante, sessaoId = sessao, origem = origem, confianca = confianca, categoria = categoria)

    @Test
    fun repositorioAtribuiIdsEListaEmOrdemNoIntervalo() {
        val r = RepositorioEmMemoria()
        r.inserir(ev(TipoEvento.SESSAO_INICIADA, 300))
        r.inserir(ev(TipoEvento.PUBLICACAO_ANALISADA, 100))
        r.inserir(ev(TipoEvento.JA_CURTIDA, 200))
        val lista = r.listar(100, 300)
        assertEquals(listOf(100L, 200L), lista.map { it.instanteMs })
        assertEquals(setOf(1L, 2L, 3L), r.listar(0, 1000).map { it.id }.toSet())
        assertEquals(3, r.contar())
    }

    @Test
    fun repositorioApagaPorDataETudo() {
        val r = RepositorioEmMemoria()
        r.inserir(ev(TipoEvento.SESSAO_INICIADA, 100))
        r.inserir(ev(TipoEvento.SESSAO_CONCLUIDA, 500))
        assertEquals(1, r.apagarAntesDe(300))
        assertEquals(1, r.contar())
        r.apagarTudo()
        assertEquals(0, r.contar())
    }

    @Test
    fun semEventosNaoHaNumerosInventados() {
        val r = agregador.resumir(emptyList())
        assertEquals(0, r.publicacoesAnalisadas)
        assertEquals(0L, r.tempoDeUtilizacaoMs)
        assertNull(r.confiancaMediaPercentual)
        assertTrue(r.categoriasMaisRelevantes.isEmpty())
    }

    @Test
    fun resumoContaCadaTipoDeEvento() {
        val t = ms(2026, 12, 14, 10)
        val eventos = listOf(
            ev(TipoEvento.SESSAO_INICIADA, t),
            ev(TipoEvento.PUBLICACAO_ANALISADA, t + 1, confianca = 90, categoria = "Academia"),
            ev(TipoEvento.PUBLICACAO_ANALISADA, t + 2, confianca = 70, categoria = "Academia"),
            ev(TipoEvento.PUBLICACAO_ANALISADA, t + 3, confianca = 80, categoria = "Games"),
            ev(TipoEvento.JA_CURTIDA, t + 4),
            ev(TipoEvento.CURTIDA_CONFIRMADA, t + 5),
            ev(TipoEvento.PUBLICACAO_IGNORADA, t + 6),
            ev(TipoEvento.PUBLICACAO_REPETIDA, t + 7),
            ev(TipoEvento.ERRO_DE_RECONHECIMENTO, t + 8),
            ev(TipoEvento.ALERTA_DE_RESTRICAO, t + 9),
            ev(TipoEvento.SESSAO_INTERROMPIDA, t + 60_000)
        )
        val r = agregador.resumir(eventos)
        assertEquals(3, r.publicacoesAnalisadas)
        assertEquals(1, r.publicacoesJaCurtidas)
        assertEquals(1, r.curtidasConfirmadas)
        assertEquals(1, r.publicacoesIgnoradas)
        assertEquals(1, r.publicacoesRepetidas)
        assertEquals(1, r.errosDeReconhecimento)
        assertEquals(1, r.alertasIdentificados)
        assertEquals(0, r.sessoesConcluidas)
        assertEquals(1, r.sessoesInterrompidas)
        assertEquals(60_000L, r.tempoDeUtilizacaoMs)
        assertEquals(80, r.confiancaMediaPercentual)
        assertEquals(listOf("Academia" to 2, "Games" to 1), r.categoriasMaisRelevantes.map { it.nome to it.ocorrencias })
    }

    @Test
    fun sessoesEmAbertoNaoContamTempo() {
        val t = ms(2026, 12, 14, 10)
        val r = agregador.resumir(listOf(ev(TipoEvento.SESSAO_INICIADA, t)))
        assertEquals(0L, r.tempoDeUtilizacaoMs)
    }

    @Test
    fun tempoSomaVariasSessoes() {
        val t = ms(2026, 12, 14, 10)
        val eventos = listOf(
            ev(TipoEvento.SESSAO_INICIADA, t, "a"), ev(TipoEvento.SESSAO_CONCLUIDA, t + 120_000, "a"),
            ev(TipoEvento.SESSAO_INICIADA, t + 500_000, "b"), ev(TipoEvento.SESSAO_CONCLUIDA, t + 560_000, "b")
        )
        val r = agregador.resumir(eventos)
        assertEquals(180_000L, r.tempoDeUtilizacaoMs)
        assertEquals(2, r.sessoesConcluidas)
    }

    @Test
    fun dadosDoLaboratorioNaoPoluemAsEstatisticasReais() {
        val t = ms(2026, 12, 14, 10)
        val eventos = listOf(
            ev(TipoEvento.PUBLICACAO_ANALISADA, t, origem = OrigemDados.LABORATORIO),
            ev(TipoEvento.PUBLICACAO_ANALISADA, t, origem = OrigemDados.REAL)
        )
        assertEquals(1, agregador.resumir(eventos).publicacoesAnalisadas)
        assertEquals(1, agregador.resumir(eventos, OrigemDados.LABORATORIO).publicacoesAnalisadas)
    }

    @Test
    fun serieDiariaTem24HorasComContagemPorHora() {
        val t = ms(2026, 12, 14, 10, 30)
        val eventos = listOf(
            ev(TipoEvento.PUBLICACAO_ANALISADA, t),
            ev(TipoEvento.PUBLICACAO_ANALISADA, t + 60_000),
            ev(TipoEvento.CURTIDA_CONFIRMADA, ms(2026, 12, 14, 15, 5)),
            ev(TipoEvento.PUBLICACAO_ANALISADA, ms(2026, 12, 13, 10, 30))
        )
        val serie = agregador.serie(eventos, PeriodoDoGrafico.DIARIO, ms(2026, 12, 14, 18))
        assertEquals(24, serie.size)
        assertEquals("10h", serie[10].rotulo)
        assertEquals(2, serie[10].publicacoesAnalisadas)
        assertEquals(1, serie[15].curtidasConfirmadas)
        assertEquals(2, serie.sumOf { it.publicacoesAnalisadas })
    }

    @Test
    fun serieSemanalTem7DiasTerminandoNaReferencia() {
        val eventos = listOf(
            ev(TipoEvento.PUBLICACAO_ANALISADA, ms(2026, 12, 14, 9)),
            ev(TipoEvento.PUBLICACAO_ANALISADA, ms(2026, 12, 8, 9)),
            ev(TipoEvento.PUBLICACAO_ANALISADA, ms(2026, 12, 7, 9))
        )
        val serie = agregador.serie(eventos, PeriodoDoGrafico.SEMANAL, ms(2026, 12, 14, 22))
        assertEquals(7, serie.size)
        assertEquals("08/12", serie.first().rotulo)
        assertEquals("14/12", serie.last().rotulo)
        assertEquals(1, serie.first().publicacoesAnalisadas)
        assertEquals(1, serie.last().publicacoesAnalisadas)
        assertEquals(2, serie.sumOf { it.publicacoesAnalisadas })
    }

    @Test
    fun serieMensalTem30Dias() {
        val serie = agregador.serie(emptyList(), PeriodoDoGrafico.MENSAL, ms(2026, 12, 14))
        assertEquals(30, serie.size)
        assertEquals("15/11", serie.first().rotulo)
        assertTrue(serie.all { it.publicacoesAnalisadas == 0 })
    }
}
