package br.com.threadsmart

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Notificações de alerta. Sem a permissão de notificações, o aviso continua aparecendo no painel. */
class Notificador(private val contexto: Context) {

    fun alertar(titulo: String, texto: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            contexto.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val gerenciador = contexto.getSystemService(NotificationManager::class.java) ?: return
        gerenciador.createNotificationChannel(
            NotificationChannel(CANAL, "Alertas do ThreadSmart", NotificationManager.IMPORTANCE_HIGH)
        )
        val abrir = PendingIntent.getActivity(
            contexto, 0, Intent(contexto, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notificacao = Notification.Builder(contexto, CANAL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        gerenciador.notify(ID_ALERTA, notificacao)
    }

    private companion object {
        const val CANAL = "alertas"
        const val ID_ALERTA = 1001
    }
}
