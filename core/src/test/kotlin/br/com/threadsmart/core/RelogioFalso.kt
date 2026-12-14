package br.com.threadsmart.core

import br.com.threadsmart.core.protecao.Relogio

/** Relógio controlável usado nos testes para simular sessões longas sem esperar. */
class RelogioFalso(var agora: Long = 0L, var dia: Long = 20_000L) : Relogio {
    override fun agoraMs(): Long = agora
    override fun diaLocal(): Long = dia

    fun avancar(ms: Long) {
        agora += ms
    }
}
