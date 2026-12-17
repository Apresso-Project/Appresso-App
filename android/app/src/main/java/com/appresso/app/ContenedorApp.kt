package com.appresso.app

import android.content.Context
import com.appresso.app.data.comandas.AlmacenAtendidas
import com.appresso.app.data.comandas.AlmacenAtendidasPreferencias
import com.appresso.app.data.auth.AlmacenSesion
import com.appresso.app.data.auth.AuthRepository
import com.appresso.app.data.auth.AuthRepositoryRemoto
import com.appresso.app.data.caja.AlmacenMovimientosCaja
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.CajaRepositoryRemoto
import com.appresso.app.data.caja.SolicitudesRetiroRepository
import com.appresso.app.data.caja.SolicitudesRetiroRepositoryRemoto
import com.appresso.app.data.clientes.ClientesRepository
import com.appresso.app.data.clientes.ClientesRepositoryRemoto
import com.appresso.app.data.cuenta.CuentaClienteRepository
import com.appresso.app.data.cuenta.CuentaClienteRepositoryRemoto
import com.appresso.app.data.cuenta.MisDatosRepository
import com.appresso.app.data.cuenta.MisDatosRepositoryRemoto
import com.appresso.app.data.catalogo.CatalogoRepository
import com.appresso.app.data.catalogo.CatalogoRepositoryRemoto
import com.appresso.app.data.cocina.CocinaRepository
import com.appresso.app.data.comandas.ComandasRepository
import com.appresso.app.data.comandas.ComandasRepositoryRemoto
import com.appresso.app.data.remote.ComandasApi
import com.appresso.app.data.caja.CierreJornadaRepository
import com.appresso.app.data.caja.CierreJornadaRepositoryRemoto
import com.appresso.app.data.remote.JornadasApi
import com.appresso.app.data.cocina.CocinaRepositoryRemoto
import com.appresso.app.data.menu.MenuRepository
import com.appresso.app.data.menu.MenuRepositoryRemoto
import com.appresso.app.data.remote.CocinaApi
import com.appresso.app.data.remote.MenuApi
import com.appresso.app.data.catalogo.InventarioRepository
import com.appresso.app.data.remote.AuthApi
import com.appresso.app.data.remote.CajaApi
import com.appresso.app.data.remote.CatalogoApi
import com.appresso.app.data.remote.BusEventosRed
import com.appresso.app.data.pagos.PagosRepository
import com.appresso.app.data.pagos.PagosRepositoryRemoto
import com.appresso.app.data.pagos.QrPagoRepository
import com.appresso.app.data.pagos.QrPagoRepositoryConImagenFija
import com.appresso.app.data.pagos.QrPagoRepositoryRemoto
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.ClientesApi
import com.appresso.app.data.remote.CuentaApi
import com.appresso.app.data.remote.DispositivosApi
import com.appresso.app.data.remote.MisDatosApi
import com.appresso.app.data.remote.PagosApi
import com.appresso.app.data.remote.QrPagoApi
import com.appresso.app.data.remote.RecompensasApi
import com.appresso.app.data.remote.SolicitudesRetiroApi
import com.appresso.app.data.remote.TokenSesionSolicitud
import com.appresso.app.data.recompensas.RecompensasRepository
import com.appresso.app.data.recompensas.RecompensasRepositoryRemoto
import com.appresso.app.data.remote.UsuariosApi
import com.appresso.app.data.tema.AlmacenTema
import com.appresso.app.data.usuarios.UsuariosRepository
import com.appresso.app.data.usuarios.UsuariosRepositoryRemoto
import com.appresso.app.push.AvisosPush
import com.appresso.app.push.RegistroDispositivo
import com.appresso.app.tiemporeal.ConexionTiempoReal
import com.appresso.app.tiemporeal.Topicos
import com.appresso.app.tiemporeal.urlTiempoReal
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Retrofit

/**
 * Crea y reúne los objetos que comparte toda la app (el almacén de sesión y el acceso al backend).
 * Es una inyección de dependencias manual: suficiente por ahora y sin librerías extra.
 */
class ContenedorApp(
    private val urlBase: String,
    /** En la app, `AlmacenSesionKeystore` (sesión cifrada, 8.4.1). */
    val almacenSesion: AlmacenSesion,
    val movimientosCaja: AlmacenMovimientosCaja,
    private val abrirQrFijo: () -> InputStream,
    /** ¿Firebase está configurado e iniciado? Sin él no hay notificaciones push (6.3.2). */
    private val firebaseActivo: () -> Boolean = { false },
) {

    /** Avisos push que llegan con la app abierta y sección pedida al tocar una notificación (6.3.2). */
    val avisos = AvisosPush()

    /** Para lo que debe terminar aunque la pantalla que lo pidió ya no exista (p. ej. la baja del teléfono). */
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cambiosDispositivo = Mutex()

    /** Canal por el que el cliente HTTP avisa de los 403 y de la pérdida de conexión. */
    val busEventosRed = BusEventosRed()

    /**
     * Un solo Retrofit para toda la app: cada petición lleva el token de [almacenSesion] y un 401
     * cierra la sesión (SCRUM-46). Las APIs nuevas se crean con `retrofit.create(MiApi::class.java)`.
     */
    val retrofit: Retrofit by lazy {
        ClienteHttp.crearRetrofit(urlBase, almacenSesion, bus = busEventosRed)
    }

    val authRepository: AuthRepository by lazy {
        AuthRepositoryRemoto(retrofit.create(AuthApi::class.java))
    }

    /** Registro y recuperación de contraseña del cliente: rutas públicas, sin token. */
    val cuentaClienteRepository: CuentaClienteRepository by lazy {
        CuentaClienteRepositoryRemoto(retrofit.create(CuentaApi::class.java))
    }

    private val catalogoRemoto by lazy {
        CatalogoRepositoryRemoto(retrofit.create(CatalogoApi::class.java))
    }

    /** Menú de solo lectura para mesero y cliente (3.3.1). */
    val menuRepository: MenuRepository by lazy {
        MenuRepositoryRemoto(retrofit.create(MenuApi::class.java))
    }

    /** Comandas activas para la pantalla de cocina (3.3.1). */
    val cocinaRepository: CocinaRepository by lazy {
        CocinaRepositoryRemoto(retrofit.create(CocinaApi::class.java))
    }

    /** Mesas y comandas: mapa de mesas, crear mesas y armar y enviar comandas (4.1.1). */
    val comandasRepository: ComandasRepository by lazy {
        ComandasRepositoryRemoto(retrofit.create(ComandasApi::class.java))
    }
    val catalogoRepository: CatalogoRepository get() = catalogoRemoto
    val inventarioRepository: InventarioRepository get() = catalogoRemoto

    val usuariosRepository: UsuariosRepository by lazy {
        UsuariosRepositoryRemoto(retrofit.create(UsuariosApi::class.java))
    }

    val clientesRepository: ClientesRepository by lazy {
        ClientesRepositoryRemoto(retrofit.create(ClientesApi::class.java))
    }

    /** Eliminación de los datos del cliente que inició sesión (Ley 1581). */
    val misDatosRepository: MisDatosRepository by lazy {
        MisDatosRepositoryRemoto(retrofit.create(MisDatosApi::class.java))
    }

    /** Cierre de la jornada de caja del cajero y del administrador (6.5.1). */
    fun cierreJornadaRepository(token: String): CierreJornadaRepository =
        CierreJornadaRepositoryRemoto(retrofit.create(JornadasApi::class.java), TokenSesionSolicitud(token))

    private val conexionesTiempoReal = mutableMapOf<String, ConexionTiempoReal>()

    private companion object {
        const val CLAVE_AVISOS = "avisos-comanda-lista"
    }

    /**
     * Reutiliza la conexión del tópico que necesita cada pantalla. Cada CONNECT toma el token de
     * la sesión actual. El menú y el inventario solo requieren eventos del catálogo.
     */
    @Synchronized
    fun tiempoReal(context: Context, topico: String = Topicos.CATALOGO): ConexionTiempoReal =
        conexionesTiempoReal.getOrPut(topico) {
            ConexionTiempoReal(
                context.applicationContext,
                urlTiempoReal(urlBase),
                topicos = setOf(topico),
                token = { almacenSesion.sesion.value?.token },
            )
        }

    /**
     * Conexión propia del aviso «comanda lista» del mesero (5.2.1). Es distinta de la que usan las pantallas
     * ([tiempoReal]) porque estas la detienen al cerrarse y el aviso debe seguir escuchando en toda la app.
     */
    @Synchronized
    fun tiempoRealDeAvisos(context: Context): ConexionTiempoReal =
        conexionesTiempoReal.getOrPut(CLAVE_AVISOS) {
            ConexionTiempoReal(
                context.applicationContext,
                urlTiempoReal(urlBase),
                topicos = setOf(Topicos.COMANDAS),
                token = { almacenSesion.sesion.value?.token },
            )
        }

    /** Qué avisos «comanda lista» ya atendió el mesero en este dispositivo. */
    @Synchronized
    fun almacenAtendidas(context: Context): AlmacenAtendidas =
        atendidas ?: AlmacenAtendidasPreferencias(
            context.applicationContext.getSharedPreferences("avisos_comanda_lista", Context.MODE_PRIVATE),
        ).also { atendidas = it }

    private var atendidas: AlmacenAtendidas? = null

    /** Modo claro u oscuro elegido en este dispositivo. */
    @Synchronized
    fun almacenTema(context: Context): AlmacenTema =
        tema ?: AlmacenTema(
            context.applicationContext.getSharedPreferences("apariencia", Context.MODE_PRIVATE),
        ).also { tema = it }

    private var tema: AlmacenTema? = null

    val pagosRepository: PagosRepository by lazy {
        PagosRepositoryRemoto(retrofit.create(PagosApi::class.java))
    }

    /** Niveles de recompensa del administrador (7.2.1). */
    val recompensasRepository: RecompensasRepository by lazy {
        RecompensasRepositoryRemoto(retrofit.create(RecompensasApi::class.java))
    }

    /** QR incluido en el APK, con la configuración del servidor como respaldo si falta el archivo. */
    val qrPagoRepository: QrPagoRepository by lazy {
        QrPagoRepositoryConImagenFija(
            abrirImagen = abrirQrFijo,
            remoto = QrPagoRepositoryRemoto(retrofit.create(QrPagoApi::class.java), ClienteHttp.crearCliente()),
        )
    }

    /** Ingresos y retiros directos del administrador (6.3.1) y solicitudes de retiro del cajero (6.3.2). */
    fun cajaRepository(token: String): CajaRepository =
        CajaRepositoryRemoto(retrofit.create(CajaApi::class.java), TokenSesionSolicitud(token))

    /** Solicitudes de retiro: el administrador las decide y el cajero ve las suyas (6.3.2). */
    fun solicitudesRetiroRepository(token: String): SolicitudesRetiroRepository =
        SolicitudesRetiroRepositoryRemoto(retrofit.create(SolicitudesRetiroApi::class.java), TokenSesionSolicitud(token))

    /**
     * Registro del teléfono para avisos push. Usa un Retrofit sin la sesión automática: el token de la
     * sesión va explícito, así la baja sale con la sesión que se está cerrando.
     */
    val registroDispositivo: RegistroDispositivo by lazy {
        RegistroDispositivo(ClienteHttp.crearRetrofit(urlBase).create(DispositivosApi::class.java), firebaseActivo)
    }

    /** Asocia este teléfono a la sesión actual. [tokenFcm]: el token nuevo que acaba de entregar FCM. */
    fun registrarDispositivo(tokenFcm: String? = null) {
        val sesion = almacenSesion.sesion.value?.token ?: return
        ambito.launch {
            cambiosDispositivo.withLock {
                if (almacenSesion.sesion.value?.token == sesion) registroDispositivo.registrar(sesion, tokenFcm)
            }
        }
    }

    /**
     * Cierra la sesión y, en segundo plano, le dice al backend que este teléfono ya no es de esa cuenta,
     * para que deje de recibir sus avisos (p. ej. los retiros que solo ve el administrador).
     */
    fun cerrarSesion() {
        val sesion = almacenSesion.sesion.value?.token
        almacenSesion.borrar()
        if (sesion != null) ambito.launch {
            cambiosDispositivo.withLock { registroDispositivo.darDeBaja(sesion) }
        }
    }
}
