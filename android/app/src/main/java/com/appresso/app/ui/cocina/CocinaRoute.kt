package com.appresso.app.ui.cocina

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.tiemporeal.InfoConexion
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** Cada cuánto se recalculan los minutos de espera de las comandas. */
private const val TICK_RELOJ_MS = 30_000L

/**
 * Conecta [CocinaScreen] con [CocinaViewModel] y con el estado de la conexión en tiempo real.
 *
 * Como la tableta de cocina se deja apoyada mientras se trabaja (5.1.1, sin acción del cocinero):
 * - la pantalla **no se apaga** mientras cocina está abierta (`keepScreenOn`); así la app sigue en primer
 *   plano y la conexión en vivo no se corta;
 * - cada alerta nueva hace sonar un **tono corto** (sin permisos extra), además de verse en pantalla.
 */
@Composable
fun CocinaRoute(
    viewModel: CocinaViewModel,
    conexion: StateFlow<InfoConexion>,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val infoConexion by conexion.collectAsStateWithLifecycle()
    val ahora by produceState(Instant.now()) {
        while (true) {
            delay(TICK_RELOJ_MS)
            value = Instant.now()
        }
    }

    val vista = LocalView.current
    DisposableEffect(vista) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }

    val tono = remember { crearTono() }
    DisposableEffect(tono) { onDispose { tono?.release() } }
    LaunchedEffect(viewModel, tono) {
        viewModel.alertas.collect { tono?.startTone(ToneGenerator.TONE_PROP_BEEP2, DURACION_TONO_MS) }
    }

    CocinaScreen(
        estado = estado,
        conexion = infoConexion,
        onReintentar = viewModel::cargar,
        onVolver = onVolver,
        modifier = modifier,
        ahora = ahora,
        onDescartarAviso = viewModel::descartarAviso,
        onAvanzar = viewModel::avanzar,
        onDescartarErrorAvance = viewModel::descartarErrorAvance,
    )
}

private const val DURACION_TONO_MS = 400

/** El generador de tonos puede fallar en algunos equipos (sin audio disponible): entonces solo se ve. */
private fun crearTono(): ToneGenerator? = try {
    ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
} catch (e: RuntimeException) {
    Log.w("Cocina", "No se pudo crear el tono de alerta", e)
    null
}
