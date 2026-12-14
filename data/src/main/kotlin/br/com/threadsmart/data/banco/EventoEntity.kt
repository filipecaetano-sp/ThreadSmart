package br.com.threadsmart.data.banco

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import br.com.threadsmart.core.armazenamento.OrigemDados
import br.com.threadsmart.core.armazenamento.RegistroEvento
import br.com.threadsmart.core.armazenamento.TipoEvento

/** Linha da tabela de eventos. O texto das publicações nunca é guardado. */
@Entity(
    tableName = "eventos",
    indices = [Index(value = ["instanteMs"]), Index(value = ["sessaoId"])]
)
data class EventoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tipo: String,
    val instanteMs: Long,
    val sessaoId: String?,
    val origem: String,
    val publicacaoId: String?,
    val confianca: Int?,
    val relevancia: Int?,
    val categoria: String?,
    val detalhe: String?
)

internal fun RegistroEvento.paraEntidade() = EventoEntity(
    id = id,
    tipo = tipo.name,
    instanteMs = instanteMs,
    sessaoId = sessaoId,
    origem = origem.name,
    publicacaoId = publicacaoId,
    confianca = confianca,
    relevancia = relevancia,
    categoria = categoria,
    detalhe = detalhe
)

/** Retorna null para linhas com tipo ou origem desconhecidos (por exemplo, de uma versão futura). */
internal fun EventoEntity.paraRegistro(): RegistroEvento? {
    val tipoEvento = TipoEvento.entries.firstOrNull { it.name == tipo } ?: return null
    val origemDados = OrigemDados.entries.firstOrNull { it.name == origem } ?: return null
    return RegistroEvento(
        id = id,
        tipo = tipoEvento,
        instanteMs = instanteMs,
        sessaoId = sessaoId,
        origem = origemDados,
        publicacaoId = publicacaoId,
        confianca = confianca,
        relevancia = relevancia,
        categoria = categoria,
        detalhe = detalhe
    )
}
