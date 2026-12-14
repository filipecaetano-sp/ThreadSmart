package br.com.threadsmart.data.banco

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/** Funções síncronas: devem ser chamadas fora da thread principal (o RepositorioRoom cuida disso). */
@Dao
interface EventoDao {
    @Insert
    fun inserir(evento: EventoEntity): Long

    @Query("SELECT * FROM eventos WHERE instanteMs >= :desdeMs AND instanteMs < :ateMs ORDER BY instanteMs ASC, id ASC")
    fun listar(desdeMs: Long, ateMs: Long): List<EventoEntity>

    @Query("SELECT COUNT(*) FROM eventos")
    fun contar(): Int

    @Query("DELETE FROM eventos WHERE instanteMs < :instanteMs")
    fun apagarAntesDe(instanteMs: Long): Int

    @Query("DELETE FROM eventos")
    fun apagarTudo()
}
