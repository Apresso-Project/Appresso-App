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
 * Canal y notificación de las solicitudes de retiro (6.3.2, RF-35). Con la app cerrada o en segundo
 * plano, Android muestra la notificación que envía el backend en este mismo canal; con la app abierta,
 * FCM se la entrega a la app ([AvisosFirebaseService]) y se muestra con [mostrar].
 */
object NotificacionesRetiro {

    /** Extra del Intent con el tipo de aviso tocado (el mismo nombre que pone FCM con `datos.tipo`). */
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

    /** Muestra el aviso. Tocarlo abre la app en «Solicitudes de retiro». */
    fun mostrar(context: Context, aviso: AvisoSolicitudRetiro, titulo: String, cuerpo: String) {
        if (!puedeNotificar(context)) return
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
            .setContentTitle(titulo)
            .setContentText(cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cuerpo))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(alTocar)
            .build()
        try {
            // La misma etiqueta que usa el backend: no se duplica si Android ya mostró la suya.
            NotificationManagerCompat.from(context).notify("solicitud-retiro-${aviso.solicitudId}", 0, notificacion)
        } catch (e: SecurityException) {
            // Se quitó el permiso justo ahora: la solicitud sigue visible en la app.
        }
    }
}
