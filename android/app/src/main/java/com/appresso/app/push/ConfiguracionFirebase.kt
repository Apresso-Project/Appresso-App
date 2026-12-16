package com.appresso.app.push

import android.content.Context
import com.appresso.app.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

/**
 * Inicia Firebase con los datos de `BuildConfig` (ver app/build.gradle.kts y android/README.md), sin
 * el plugin google-services. Si faltan, la app funciona igual, sin notificaciones push.
 */
object ConfiguracionFirebase {

    fun configurada(): Boolean = listOf(
        BuildConfig.FIREBASE_APP_ID,
        BuildConfig.FIREBASE_API_KEY,
        BuildConfig.FIREBASE_PROJECT_ID,
        BuildConfig.FIREBASE_SENDER_ID,
    ).all { it.isNotBlank() }

    /** Inicia Firebase una sola vez. Devuelve false si no hay configuración o no se pudo iniciar. */
    @Synchronized
    fun iniciar(context: Context): Boolean {
        if (!configurada()) return false
        if (FirebaseApp.getApps(context).isNotEmpty()) return true
        return try {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                    .build(),
            )
            true
        } catch (e: IllegalStateException) {
            false
        }
    }
}
