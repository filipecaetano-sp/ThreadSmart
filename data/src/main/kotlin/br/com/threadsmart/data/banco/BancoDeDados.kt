package br.com.threadsmart.data.banco

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [EventoEntity::class], version = 1, exportSchema = true)
abstract class BancoDeDados : RoomDatabase() {
    abstract fun eventoDao(): EventoDao

    companion object {
        private const val NOME_DO_ARQUIVO = "threadsmart.db"

        fun criar(contexto: Context): BancoDeDados =
            Room.databaseBuilder(contexto.applicationContext, BancoDeDados::class.java, NOME_DO_ARQUIVO).build()
    }
}
