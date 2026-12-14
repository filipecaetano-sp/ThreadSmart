package br.com.threadsmart.data.configuracao

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.threadsmart.core.config.CodificadorDeConfiguracoes
import br.com.threadsmart.core.config.ConfiguracoesApp
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStoreDeConfiguracoes: DataStore<Preferences> by preferencesDataStore(
    name = "threadsmart_configuracoes"
)

/**
 * Persistência das configurações no DataStore. Toda a lógica de conversão e de validação
 * está em [CodificadorDeConfiguracoes] (no núcleo, com testes); aqui só se grava e se lê o mapa.
 */
class RepositorioDeConfiguracoes(private val dataStore: DataStore<Preferences>) {

    constructor(contexto: Context) : this(contexto.applicationContext.dataStoreDeConfiguracoes)

    /** Emite as configurações atuais e a cada alteração. Dados ilegíveis resultam nos padrões. */
    val configuracoes: Flow<ConfiguracoesApp> = dataStore.data
        .catch { erro ->
            if (erro is IOException) emit(emptyPreferences()) else throw erro
        }
        .map { preferencias -> CodificadorDeConfiguracoes.deMapa(preferencias.paraMapa()) }

    suspend fun salvar(configuracoes: ConfiguracoesApp) {
        dataStore.edit { preferencias ->
            preferencias.clear()
            CodificadorDeConfiguracoes.paraMapa(configuracoes).forEach { (nome, valor) ->
                preferencias.gravar(nome, valor)
            }
        }
    }

    /** Apaga todas as configurações salvas, voltando aos padrões. */
    suspend fun restaurarPadroes() {
        dataStore.edit { it.clear() }
    }
}

private fun Preferences.paraMapa(): Map<String, Any?> = asMap().mapKeys { it.key.name }

private fun MutablePreferences.gravar(nome: String, valor: Any) {
    when (valor) {
        is Int -> this[intPreferencesKey(nome)] = valor
        is Long -> this[longPreferencesKey(nome)] = valor
        is Boolean -> this[booleanPreferencesKey(nome)] = valor
        is String -> this[stringPreferencesKey(nome)] = valor
        is Set<*> -> this[stringSetPreferencesKey(nome)] = valor.filterIsInstance<String>().toSet()
    }
}
