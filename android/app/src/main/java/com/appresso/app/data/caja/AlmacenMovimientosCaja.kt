package com.appresso.app.data.caja

import com.appresso.app.data.auth.CifradorSesion
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Lo que registra el formulario de caja. [SOLICITUD_RETIRO] es la petición de retiro del cajero
 * (6.3.2): usa el mismo formulario (valor y motivo) y el mismo cuidado con los reintentos, pero no
 * mueve el saldo hasta que el administrador la aprueba.
 */
enum class TipoMovimiento { INGRESO, RETIRO, SOLICITUD_RETIRO }

@Serializable
data class IntentoMovimiento(val id: String, val valor: String, val fecha: String, val concepto: String)

interface MovimientoPendiente {
    suspend fun leer(): IntentoMovimiento?
    suspend fun conservar(intento: IntentoMovimiento): IntentoMovimiento
    suspend fun resolver(id: String)
}

/** Datos cifrados de la operación, en almacenamiento privado excluido de las copias de seguridad. */
class AlmacenMovimientosCaja(
    private val directorio: Path,
    private val cifrador: CifradorSesion,
    private val servidor: String,
) {
    private val mutex = Mutex()

    fun paraCuenta(token: String, tipo: TipoMovimiento): MovimientoPendiente? {
        val usuarioId = idDeCuenta(token) ?: return null
        val clave = MessageDigest.getInstance("SHA-256")
            .digest("${servidor.trimEnd('/')}/$usuarioId/${tipo.name}".toByteArray())
        val archivo = directorio.resolve(Base64.getUrlEncoder().withoutPadding().encodeToString(clave))

        return object : MovimientoPendiente {
            override suspend fun leer() = acceso { leerArchivo(archivo) }

            override suspend fun conservar(intento: IntentoMovimiento) = acceso {
                leerArchivo(archivo) ?: intento.also { guardarArchivo(archivo, it) }
            }

            override suspend fun resolver(id: String) {
                acceso<Unit> {
                    if (leerArchivo(archivo)?.id == id) Files.deleteIfExists(archivo)
                }
            }
        }
    }

    private suspend fun <T> acceso(accion: () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { accion() } }

    private fun leerArchivo(archivo: Path): IntentoMovimiento? {
        val datos = try {
            Files.readAllBytes(archivo)
        } catch (_: NoSuchFileException) {
            return null
        }
        return Json.decodeFromString<IntentoMovimiento>(cifrador.descifrar(datos.toString(Charsets.UTF_8)))
    }

    private fun guardarArchivo(archivo: Path, intento: IntentoMovimiento) {
        val datos = cifrador.cifrar(Json.encodeToString(intento)).toByteArray()
        Files.createDirectories(directorio)
        val temporal = Files.createTempFile(directorio, "movimiento-", ".tmp")
        try {
            FileOutputStream(temporal.toFile()).use { salida ->
                salida.write(datos)
                salida.fd.sync()
            }
            Files.move(temporal, archivo, ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporal)
        }
    }

    // El sub identifica el espacio local de la cuenta. El servidor valida el JWT en cada petición.
    private fun idDeCuenta(token: String): Long? {
        val payload = token.split('.', limit = 3).getOrNull(1) ?: return null
        return try {
            val contenido = Base64.getUrlDecoder().decode(payload).toString(Charsets.UTF_8)
            val datos = Json.parseToJsonElement(contenido) as? JsonObject
            (datos?.get("sub") as? JsonPrimitive)?.content?.toLongOrNull()?.takeIf { it > 0 }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
