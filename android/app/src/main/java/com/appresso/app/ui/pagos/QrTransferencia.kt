package com.appresso.app.ui.pagos

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.ui.theme.AppressoTheme

/** Lado máximo del QR en pantalla: grande para escanearlo a un brazo de distancia, sin salirse en tabletas. */
private val LADO_MAXIMO_QR = 360.dp

/** Margen blanco alrededor del código («zona de silencio»): sin él muchos lectores no lo reconocen. */
private val MARGEN_QR = 20.dp

/**
 * QR del establecimiento para pagar por transferencia (6.2.1, SCRUM-153). Se muestra sobre fondo
 * blanco con margen, a todo el ancho disponible, y sube el brillo al máximo mientras está visible
 * para que se pueda escanear desde otro teléfono. Si falta configurarlo, lo avisa.
 *
 * Ver el QR no registra el pago: después de revisar el comprobante se confirma con el botón de
 * siempre (SCRUM-154).
 */
@Composable
fun SeccionQrTransferencia(
    estado: EstadoQr,
    onReintentar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (estado) {
            EstadoQr.NoSolicitado, EstadoQr.Cargando -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = AppressoTheme.colores.primario)
                Text(stringResource(R.string.qr_cargando), color = AppressoTheme.colores.textoSecundario, style = MaterialTheme.typography.bodyMedium)
            }

            EstadoQr.NoConfigurado -> AvisoQr(
                texto = stringResource(R.string.qr_no_configurado),
                onReintentar = onReintentar,
            )

            is EstadoQr.Error -> AvisoQr(
                texto = stringResource(
                    when (estado.motivo) {
                        ErrorQr.SIN_CONEXION -> R.string.qr_error_sin_conexion
                        ErrorQr.IMAGEN_NO_DISPONIBLE -> R.string.qr_error_imagen
                        ErrorQr.SIN_PERMISO -> R.string.qr_error_sin_permiso
                        ErrorQr.ERROR_DEL_SERVIDOR -> R.string.qr_error_servidor
                    },
                ),
                onReintentar = onReintentar,
            )

            is EstadoQr.Listo -> {
                val imagen = remember(estado.imagen) { decodificarQr(estado.imagen) }
                if (imagen == null) {
                    AvisoQr(texto = stringResource(R.string.qr_error_imagen), onReintentar = onReintentar)
                } else {
                    CodigoQr(imagen, estado.nombreEstablecimiento)
                }
            }
        }
    }
}

@Composable
private fun CodigoQr(imagen: Bitmap, nombreEstablecimiento: String?) {
    BrilloMaximoMientrasSeMuestra()
    Text(
        text = stringResource(R.string.qr_instruccion_escanear),
        style = MaterialTheme.typography.titleMedium,
        color = AppressoTheme.colores.primario,
        modifier = Modifier.fillMaxWidth(),
    )
    val descripcion = nombreEstablecimiento?.let { stringResource(R.string.qr_descripcion_con_nombre, it) }
        ?: stringResource(R.string.qr_descripcion)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val lado = minOf(maxWidth, LADO_MAXIMO_QR)
        val ladoImagenPx = with(LocalDensity.current) { (lado - MARGEN_QR * 2).toPx() }
        // Al ampliar un QR pequeño se copian los píxeles tal cual (bordes nítidos); al reducir uno
        // grande se suaviza para no perder módulos.
        val calidad = if (imagen.width < ladoImagenPx) FilterQuality.None else FilterQuality.High
        Box(
            modifier = Modifier
                .width(lado)
                .border(BorderStroke(1.dp, AppressoTheme.colores.textoSecundario.copy(alpha = 0.4f)), RoundedCornerShape(12.dp))
                // Siempre blanco, también en tema oscuro: el contraste del QR depende de ello.
                .background(Color.White, RoundedCornerShape(12.dp))
                .padding(MARGEN_QR),
        ) {
            Image(
                bitmap = imagen.asImageBitmap(),
                contentDescription = descripcion,
                contentScale = ContentScale.Fit,
                filterQuality = calidad,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(imagen.width.toFloat() / imagen.height.toFloat()),
            )
        }
    }
    nombreEstablecimiento?.let {
        Text(
            text = stringResource(R.string.qr_cuenta_de, it),
            style = MaterialTheme.typography.bodyLarge,
            color = AppressoTheme.colores.texto,
        )
    }
    Text(
        text = stringResource(R.string.qr_instruccion_comprobante),
        style = MaterialTheme.typography.bodyMedium,
        color = AppressoTheme.colores.textoSecundario,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AvisoQr(texto: String, onReintentar: () -> Unit) {
    Text(
        text = texto,
        color = AppressoTheme.colores.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(onClick = onReintentar, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.qr_reintentar))
    }
}

/**
 * Sube el brillo de la ventana al máximo y mantiene la pantalla encendida mientras el QR está
 * visible; al salir deja el brillo como estaba.
 */
@Composable
private fun BrilloMaximoMientrasSeMuestra() {
    val vista = LocalView.current
    val actividad = LocalContext.current.actividad()
    DisposableEffect(vista, actividad) {
        val ventana = actividad?.window
        val brilloAnterior = ventana?.attributes?.screenBrightness
        vista.keepScreenOn = true
        ventana?.let {
            it.attributes = it.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            }
        }
        onDispose {
            vista.keepScreenOn = false
            if (ventana != null && brilloAnterior != null) {
                ventana.attributes = ventana.attributes.apply { screenBrightness = brilloAnterior }
            }
        }
    }
}

private tailrec fun Context.actividad(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> null
}

/**
 * Decodifica la imagen del QR. Si es muy grande la reduce (en potencias de 2) para no gastar memoria;
 * devuelve null si los bytes no son una imagen.
 */
internal fun decodificarQr(bytes: ByteArray, ladoMaximo: Int = 2048): Bitmap? {
    val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
    if (limites.outWidth <= 0 || limites.outHeight <= 0) return null
    var muestra = 1
    while (maxOf(limites.outWidth, limites.outHeight) / muestra > ladoMaximo) muestra *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })
}
