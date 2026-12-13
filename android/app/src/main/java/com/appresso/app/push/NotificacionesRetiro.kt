package com.appresso.app.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.appresso.app.MainActivity
import com.appresso.app.R

/**
 * Canal y notificaciones locales de retiro (6.3.2, RF-35).
 */
object NotificacionesRetiro {

    /** Extra del Intent con el tipo de aviso tocado. */
    const val EXTRA_TIPO = "tipo"

    fun crearCanal(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(
            AvisoSolicitudRetiro.CANAL,
            context.getString(R.string.push_canal_solicitudes),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = context.getString(R.string.push_canal_solicitudes_desc) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    fun puedeNotificar(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun limpiar(context: Context) {
        val gestor = context.getSystemService(NotificationManager::class.java)
        gestor.activeNotifications.filter { it.notification.channelId == AvisoSolicitudRetiro.CANAL }
            .forEach { gestor.cancel(it.tag, it.id) }
    }

    /** Publica el aviso. Tocarlo abre la app en «Solicitudes de retiro». */
    fun mostrar(context: Context, aviso: AvisoSolicitudRetiro): Boolean {
        if (!puedeNotificar(context)) return false
        val gestor = NotificationManagerCompat.from(context)
        if (!gestor.areNotificationsEnabled()) return false
        val abrir = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_TIPO, AvisoSolicitudRetiro.TIPO)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val alTocar = PendingIntent.getActivity(
            context,
            aviso.solicitudId.toInt(),
            abrir,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notificacion = NotificationCompat.Builder(context, AvisoSolicitudRetiro.CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(aviso.titulo)
            .setContentText(aviso.cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(aviso.cuerpo))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(alTocar)
            .build()
        return try {
            gestor.notify("solicitud-retiro-${aviso.solicitudId}", 0, notificacion)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}
