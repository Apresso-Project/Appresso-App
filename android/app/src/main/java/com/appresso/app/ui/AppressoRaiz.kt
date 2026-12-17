package com.appresso.app.ui

import android.Manifest
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.ContenedorApp
import com.appresso.app.R
import com.appresso.app.data.auth.TokenSesion
import com.appresso.app.data.catalogo.Producto
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.EventoRed
import com.appresso.app.permisos.Accion
import com.appresso.app.permisos.Opcion
import com.appresso.app.ui.cliente.ClienteApp
import com.appresso.app.ui.caja.CierreJornadaRoute
import com.appresso.app.ui.clientes.ClientesRoute
import com.appresso.app.ui.recompensas.NivelesRoute
import com.appresso.app.ui.recompensas.NivelesViewModel
import com.appresso.app.ui.recompensas.OpcionProducto
import com.appresso.app.ui.comandas.ComandaRoute
import com.appresso.app.ui.comandas.AvisosComandaListaViewModel
import com.appresso.app.ui.comandas.BannerComandasListas
import com.appresso.app.ui.comandas.ComandaViewModel
import com.appresso.app.ui.comandas.ListadoComandasRoute
import com.appresso.app.ui.comandas.ListadoComandasViewModel
import com.appresso.app.ui.comandas.MesasRoute
import com.appresso.app.ui.comandas.MesasViewModel
import com.appresso.app.ui.comandas.PasoComanda
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.ui.cocina.CocinaRoute
import com.appresso.app.ui.cocina.CocinaViewModel
import com.appresso.app.ui.clientes.ClientesViewModel
import com.appresso.app.ui.cuenta.MisDatosRoute
import com.appresso.app.ui.cuenta.MisDatosViewModel
import com.appresso.app.ui.cuenta.RecuperarContrasenaRoute
import com.appresso.app.ui.cuenta.RecuperarContrasenaViewModel
import com.appresso.app.ui.cuenta.RegistroClienteRoute
import com.appresso.app.ui.cuenta.RegistroClienteViewModel
import com.appresso.app.permisos.puede
import com.appresso.app.permisos.puedeVer
import com.appresso.app.push.AvisoSolicitudRetiro
import com.appresso.app.push.NotificacionesRetiro
import com.appresso.app.ui.caja.CajaRoute
import com.appresso.app.ui.caja.SolicitudesRetiroRoute
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.ui.catalogo.CategoriasRoute
import com.appresso.app.ui.catalogo.CategoriasViewModel
import com.appresso.app.ui.catalogo.HistorialInventarioRoute
import com.appresso.app.ui.catalogo.InventarioViewModel
import com.appresso.app.ui.catalogo.ProductosRoute
import com.appresso.app.ui.catalogo.ProductosViewModel
import com.appresso.app.ui.inicio.InicioScreen
import com.appresso.app.ui.inicio.SeccionProvisionalScreen
import com.appresso.app.ui.login.LoginRoute
import com.appresso.app.ui.login.LoginViewModel
import com.appresso.app.ui.menu.MenuRoute
import com.appresso.app.ui.menu.MenuViewModel
import com.appresso.app.ui.mispuntos.MisPuntosViewModel
import com.appresso.app.ui.pagos.CobrosRoute
import com.appresso.app.ui.usuarios.UsuariosRoute
import com.appresso.app.ui.usuarios.UsuariosViewModel
import com.appresso.app.tiemporeal.MedidorCocina
import com.appresso.app.tiemporeal.Topicos
import com.appresso.app.tiemporeal.cambiosDeCatalogo
import com.appresso.app.tiemporeal.EstadoConexion
import com.appresso.app.tiemporeal.cambiosDeAvisoLista
import com.appresso.app.tiemporeal.cambiosDeCocina
import com.appresso.app.tiemporeal.comoResincronizacion
import com.appresso.app.tiemporeal.respaldoSinConexion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import java.util.UUID

/**
 * Raíz de la app: elige la pantalla según la sesión y la sección abierta (ver [destinoPara]).
 *
 * Al iniciar sesión el almacén emite la sesión y la pantalla cambia sola, sin una librería de
 * navegación. Lo mismo al cerrarla: con el botón "Cerrar sesión" o cuando el backend responde 401
 * (InterceptorSesion), la sesión se borra y se vuelve al login.
 *
 * También muestra, sobre cualquier pantalla, los avisos de pérdida de conexión y de acceso
 * denegado (403) que publica el cliente HTTP.
 *
 * Sin sesión, además del login están las pantallas públicas del cliente: crear su cuenta y
 * recuperar su contraseña ([PantallaPublica]).
 *
 * Para conectar la pantalla real de un módulo, reemplaza su caso en [Seccion] (abajo).
 */
@Composable
fun AppressoRaiz(contenedor: ContenedorApp) {
    val sesion by contenedor.almacenSesion.sesion.collectAsStateWithLifecycle()
    val almacenTema = contenedor.almacenTema(LocalContext.current)
    val modoTema by almacenTema.modo.collectAsStateWithLifecycle()
    // La sección abierta se conserva al girar la pantalla, pero una sesión nueva (otro usuario u
    // otro rol) siempre empieza en su inicio: por eso depende del token.
    var abierta by rememberSaveable(sesion?.token) { mutableStateOf<Opcion?>(null) }
    val listaInicio = key(sesion?.token) { rememberLazyListState() }

    val snackbar = remember { SnackbarHostState() }
    val textoSinConexion = stringResource(R.string.login_error_no_connection)
    val textoProhibido = stringResource(R.string.error_prohibido)

    AvisosPushDeLaSesion(contenedor, sesion?.token, sesion?.rol, onAbrir = { abierta = it })

    LaunchedEffect(contenedor) {
        contenedor.busEventosRed.eventos.collect { evento ->
            snackbar.showSnackbar(
                when (evento) {
                    EventoRed.SIN_CONEXION -> textoSinConexion
                    EventoRed.PROHIBIDO -> textoProhibido
                },
            )
        }
    }

    // contentWindowInsets en cero: cada pantalla ya deja su espacio para la barra de estado
    // (statusBarsPadding) y pinta su cabecera Espresso detrás de ella. Con los márgenes por defecto
    // del Scaffold, ese espacio se sumaba dos veces y aparecía una franja clara arriba.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding()) },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            val destino = destinoPara(sesion, abierta)
            // El mesero ve el aviso «comanda lista» en toda la app, hasta que lo atienda (5.2.1, RF-25).
            val rolDelAviso = (destino as? Destino.Inicio)?.rol ?: (destino as? Destino.Seccion)?.rol
            ConAvisoComandaLista(
                activo = rolDelAviso != null && puede(rolDelAviso, Accion.RECIBIR_AVISO_COMANDA_LISTA),
                contenedor = contenedor,
                token = sesion?.token,
            ) {
                when (destino) {
                    Destino.Login -> PantallasPublicas(contenedor)

                    is Destino.Inicio -> if (destino.rol == Rol.CLIENTE) {
                        val token = checkNotNull(sesion).token
                        key(token) {
                            val puntos: MisPuntosViewModel = viewModel(
                                key = "mis-puntos-$token",
                                factory = MisPuntosViewModel.factory(contenedor.clientesRepository),
                            )
                            val misDatos: MisDatosViewModel = viewModel(
                                key = "mis-datos-$token",
                                factory = MisDatosViewModel.factory(contenedor.misDatosRepository),
                            )
                            ConMenuActualizado(contenedor, token) { menu ->
                                ClienteApp(
                                    nombre = destino.nombre,
                                    menu = menu,
                                    puntos = puntos,
                                    misDatos = misDatos,
                                    modoTema = modoTema,
                                    onCambiarTema = almacenTema::cambiar,
                                    onCerrarSesion = { contenedor.cerrarSesion() },
                                )
                            }
                        }
                    } else InicioScreen(
                        nombre = destino.nombre,
                        rol = destino.rol,
                        opciones = destino.opciones,
                        onAbrir = { abierta = it },
                        modoTema = modoTema,
                        onCambiarTema = almacenTema::cambiar,
                        onCerrarSesion = { contenedor.cerrarSesion() },
                        estadoLista = listaInicio,
                        productosConStockBajo = if (puede(destino.rol, Accion.GESTIONAR_INVENTARIO)) {
                            observarStockBajo(contenedor, sesion?.token)
                        } else emptyList(),
                    )

                    is Destino.Seccion -> {
                        BackHandler { abierta = null }
                        Seccion(destino, contenedor, token = sesion?.token, onVolver = { abierta = null }, onAbrir = { abierta = it })
                    }
                }
            }
        }
    }
}

/**
 * Avisos push de la sesión (6.3.2, RF-35):
 * - registra este teléfono para la cuenta que inició sesión (el backend le envía sus avisos);
 * - al administrador, desde Android 13, le pide permiso para mostrar notificaciones;
 * - si se tocó un aviso de solicitud de retiro, abre esa sección (si no hay sesión, espera al login).
 */
@Composable
private fun AvisosPushDeLaSesion(contenedor: ContenedorApp, token: String?, rol: Rol?, onAbrir: (Opcion) -> Unit) {
    val contexto = LocalContext.current
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(token) {
        if (token == null || rol == null) return@LaunchedEffect
        contenedor.registrarDispositivo()
        if (puede(rol, Accion.DECIDIR_RETIRO) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificacionesRetiro.puedeNotificar(contexto)
        ) {
            pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val pedida by contenedor.avisos.seccionPedida.collectAsStateWithLifecycle()
    LaunchedEffect(pedida, token) {
        if (pedida != AvisoSolicitudRetiro.TIPO || token == null || rol == null) return@LaunchedEffect
        if (puede(rol, Accion.DECIDIR_RETIRO)) onAbrir(Opcion.SOLICITUDES_RETIRO)
        contenedor.avisos.atendida()
    }
}

/**
 * Pone encima de [contenido] la franja «Comanda lista» del mesero (5.2.1, SCRUM-150) cuando [activo].
 *
 * Escucha los cambios de comandas por su propia conexión en vivo (no la de las pantallas, que se detiene
 * al cerrarlas); mientras no haya conexión relee cada 5 s, igual que cocina. Con la franja visible, el
 * contenido cede la barra de estado a la franja para no duplicar el espacio.
 */
@Composable
private fun ConAvisoComandaLista(
    activo: Boolean,
    contenedor: ContenedorApp,
    token: String?,
    contenido: @Composable () -> Unit,
) {
    if (!activo) {
        contenido()
        return
    }
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val conexion = remember(contenedor, token) { contenedor.tiempoRealDeAvisos(contexto) }
    DisposableEffect(conexion, ciclo) {
        ciclo.addObserver(conexion)
        onDispose {
            ciclo.removeObserver(conexion)
            conexion.detener()
        }
    }
    // Un medidor por visita; cada cambio se mide hasta que el aviso está en pantalla (SCRUM-151).
    // `adb logcat -s AvisoMesero`.
    val medidor = remember { MedidorCocina(registro = { Log.i("AvisoMesero", it) }) }
    val viewModel: AvisosComandaListaViewModel = viewModel(
        key = "avisos-lista-$token",
        factory = AvisosComandaListaViewModel.factory(
            contenedor.comandasRepository,
            contenedor.almacenAtendidas(contexto),
            medidor,
        ),
    )
    LifecycleStartEffect(viewModel) {
        viewModel.reanudar()
        onStopOrDispose { viewModel.pausar() }
    }
    val cambios = remember(conexion) {
        merge(
            conexion.eventos.cambiosDeAvisoLista(),
            conexion.resincronizar.comoResincronizacion(),
            conexion.estado.filter { it.estado == EstadoConexion.CONECTADO }.comoResincronizacion(),
            conexion.estado.respaldoSinConexion(),
        )
    }
    LaunchedEffect(viewModel, cambios) { cambios.collect { viewModel.alCambiar(it) } }
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BannerComandasListas(
            avisos = estado.avisos,
            desactualizado = estado.desactualizado,
            onAtender = viewModel::atender,
        )
        Box(
            Modifier
                .weight(1f)
                .then(if (estado.avisos.isNotEmpty()) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        ) { contenido() }
    }
}

@Composable
private fun observarStockBajo(contenedor: ContenedorApp, token: String?): List<Producto> {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val tiempoReal = remember(contenedor) { contenedor.tiempoReal(contexto) }
    var productos by remember(token) { mutableStateOf(emptyList<Producto>()) }
    DisposableEffect(tiempoReal, ciclo, token) {
        ciclo.addObserver(tiempoReal)
        onDispose {
            ciclo.removeObserver(tiempoReal)
            tiempoReal.detener()
        }
    }

    LaunchedEffect(tiempoReal, token) {
        merge(
            tiempoReal.eventos.cambiosDeCatalogo(),
            tiempoReal.resincronizar.map { },
            tiempoReal.estado.filter { it.estado == EstadoConexion.CONECTADO }.map { },
        ).onStart { emit(Unit) }.conflate().collect {
            val resultado = contenedor.inventarioRepository.alertas()
            if (resultado is ResultadoCatalogo.Exito) productos = resultado.valor
        }
    }
    return productos
}

/** Las pantallas a las que se llega sin sesión. */
private enum class PantallaPublica { LOGIN, REGISTRO, RECUPERAR }

/**
 * El login y las pantallas públicas del cliente. Al terminar el registro o la recuperación se vuelve
 * al login con el documento ya escrito. Cada visita al registro o a la recuperación empieza de cero.
 */
@Composable
private fun PantallasPublicas(contenedor: ContenedorApp) {
    var pantalla by rememberSaveable { mutableStateOf(PantallaPublica.LOGIN) }
    // Cambia en cada visita, para que el formulario anterior no reaparezca al volver a entrar.
    var visita by rememberSaveable { mutableIntStateOf(0) }
    val login: LoginViewModel = viewModel(
        factory = LoginViewModel.factory(contenedor.authRepository, contenedor.almacenSesion),
    )
    val alLogin: (String?) -> Unit = { documento ->
        if (!documento.isNullOrBlank()) login.onIdentificadorChange(documento)
        pantalla = PantallaPublica.LOGIN
    }
    val abrir: (PantallaPublica) -> Unit = {
        visita++
        pantalla = it
    }

    when (pantalla) {
        PantallaPublica.LOGIN -> LoginRoute(
            viewModel = login,
            onCrearCuenta = { abrir(PantallaPublica.REGISTRO) },
            onOlvideContrasena = { abrir(PantallaPublica.RECUPERAR) },
        )

        PantallaPublica.REGISTRO -> {
            BackHandler { alLogin(null) }
            val viewModel: RegistroClienteViewModel = viewModel(
                key = "registro-$visita",
                factory = RegistroClienteViewModel.factory(contenedor.cuentaClienteRepository),
            )
            RegistroClienteRoute(viewModel = viewModel, onVolver = { alLogin(null) }, onIrAlLogin = alLogin)
        }

        PantallaPublica.RECUPERAR -> {
            BackHandler { alLogin(null) }
            val viewModel: RecuperarContrasenaViewModel = viewModel(
                key = "recuperar-$visita",
                factory = RecuperarContrasenaViewModel.factory(contenedor.cuentaClienteRepository),
            )
            RecuperarContrasenaRoute(viewModel = viewModel, onVolver = { alLogin(null) }, onIrAlLogin = alLogin)
        }
    }
}

/**
 * La pantalla de cada sección. Las que aún no tienen módulo son provisionales; cada módulo reemplaza
 * la suya con su caso. [onAbrir] pasa a otra sección (p. ej. del cierre a las solicitudes de retiro).
 */
@Composable
private fun Seccion(
    destino: Destino.Seccion,
    contenedor: ContenedorApp,
    token: String?,
    onVolver: () -> Unit,
    onAbrir: (Opcion) -> Unit = {},
) {
    when (destino.opcion) {
        // Solo el administrador gestiona el catálogo; el mesero y el cliente ven el menú de solo
        // lectura desde su propia opción (Opcion.MENU).
        Opcion.PRODUCTOS_E_INVENTARIO -> if (puede(destino.rol, Accion.GESTIONAR_CATALOGO)) {
            Catalogo(contenedor, token, onVolver)
        } else {
            SeccionProvisionalScreen(opcion = destino.opcion, onVolver = onVolver)
        }

        Opcion.MENU -> MenuSeccion(contenedor, token, onVolver, mostrarExistencias = destino.rol != Rol.CLIENTE)

        Opcion.COCINA -> CocinaSeccion(destino.rol, contenedor, token, onVolver)

        Opcion.MESAS_Y_COMANDAS -> MesasYComandasSeccion(destino.rol, contenedor, token, onVolver)

        Opcion.USUARIOS -> {
            // La clave evita que otra cuenta que inicie sesión después herede la lista anterior.
            val viewModel: UsuariosViewModel = viewModel(
                key = "usuarios-$token",
                factory = UsuariosViewModel.factory(contenedor.usuariosRepository),
            )
            UsuariosRoute(
                viewModel = viewModel,
                onVolver = onVolver,
                miId = token?.let(TokenSesion::idDeUsuario),
            )
        }

        Opcion.CLIENTES -> {
            val viewModel: ClientesViewModel = viewModel(
                key = "clientes-$token",
                factory = ClientesViewModel.factory(contenedor.clientesRepository),
            )
            ClientesRoute(
                viewModel = viewModel,
                onVolver = onVolver,
            )
        }

        Opcion.MIS_DATOS -> {
            val viewModel: MisDatosViewModel = viewModel(
                key = "mis-datos-$token",
                factory = MisDatosViewModel.factory(contenedor.misDatosRepository),
            )
            MisDatosRoute(
                viewModel = viewModel,
                onVolver = onVolver,
                onCerrarSesion = { contenedor.almacenSesion.borrar() },
            )
        }

        // 7.2.1: el administrador gestiona los niveles. El cliente sigue con la sección provisional
        // hasta 7.2.2 / 7.3.1 (consulta de puntos y canjes).
        Opcion.RECOMPENSAS_Y_PROMOCIONES -> if (puede(destino.rol, Accion.GESTIONAR_RECOMPENSAS)) {
            val viewModel: NivelesViewModel = viewModel(
                key = "niveles-$token",
                factory = NivelesViewModel.factory(contenedor.recompensasRepository) {
                    when (val r = contenedor.catalogoRepository.listarProductos()) {
                        is ResultadoCatalogo.Exito ->
                            ResultadoCatalogo.Exito(r.valor.filter { it.enElMenu }.map { OpcionProducto(it.id, it.nombre) })
                        is ResultadoCatalogo.DatosInvalidos -> r
                        is ResultadoCatalogo.Conflicto -> r
                        is ResultadoCatalogo.SinPermiso -> r
                        ResultadoCatalogo.SesionInvalida -> ResultadoCatalogo.SesionInvalida
                        ResultadoCatalogo.NoEncontrado -> ResultadoCatalogo.NoEncontrado
                        ResultadoCatalogo.SinConexion -> ResultadoCatalogo.SinConexion
                        ResultadoCatalogo.ErrorDelServidor -> ResultadoCatalogo.ErrorDelServidor
                    }
                },
            )
            NivelesRoute(viewModel = viewModel, onVolver = onVolver)
        } else {
            SeccionProvisionalScreen(opcion = destino.opcion, onVolver = onVolver)
        }

        Opcion.COBROS -> CobrosRoute(
            rol = destino.rol,
            token = token,
            repositorio = contenedor.pagosRepository,
            consultarComanda = contenedor.comandasRepository::consultarComanda,
            cambiosComandas = cambiosDeComandas(contenedor, token),
            onVolver = onVolver,
            qrRepositorio = contenedor.qrPagoRepository,
        )

        // El cajero entra a «Caja» para cerrar la jornada (6.5.1). Los ingresos, los retiros directos y
        // el saldo son solo del administrador (RF-32, RF-33), que abre el cierre desde su sección.
        Opcion.CAJA -> {
            val puedeOperar = listOf(Accion.VER_SALDOS, Accion.REGISTRAR_INGRESO, Accion.REGISTRAR_RETIRO)
                .all { puede(destino.rol, it) }
            val puedeCerrar = puede(destino.rol, Accion.CERRAR_CAJA)
            // Cada visita a la sección y cada apertura del cierre muestran los totales del momento.
            val visitaSeccion = rememberSaveable(token) { UUID.randomUUID().toString() }
            var visitasCierre by rememberSaveable(token) { mutableIntStateOf(0) }
            var enCierre by rememberSaveable(token) { mutableStateOf(false) }
            val ingreso = remember(contenedor, token, puedeOperar) {
                token?.takeIf { puedeOperar }?.let { contenedor.movimientosCaja.paraCuenta(it, TipoMovimiento.INGRESO) }
            }
            val retiro = remember(contenedor, token, puedeOperar) {
                token?.takeIf { puedeOperar }?.let { contenedor.movimientosCaja.paraCuenta(it, TipoMovimiento.RETIRO) }
            }
            if (token != null && puedeCerrar && (enCierre || !puedeOperar)) {
                val cierre = remember(contenedor, token) { contenedor.cierreJornadaRepository(token) }
                CierreJornadaRoute(
                    token = token,
                    visita = "$visitaSeccion-$visitasCierre",
                    puedeRetirar = puede(destino.rol, Accion.REGISTRAR_RETIRO),
                    repositorio = cierre,
                    // El cajero no retira al cerrar: pide el retiro con una solicitud (6.3.2).
                    onSolicitarRetiro = if (!puede(destino.rol, Accion.REGISTRAR_RETIRO) &&
                        puedeVer(destino.rol, Opcion.SOLICITUDES_RETIRO)
                    ) {
                        { onAbrir(Opcion.SOLICITUDES_RETIRO) }
                    } else {
                        null
                    },
                    onVolver = if (puedeOperar) {
                        { enCierre = false }
                    } else {
                        onVolver
                    },
                )
            } else if (token != null && ingreso != null && retiro != null) {
                val repositorio = remember(contenedor, token) { contenedor.cajaRepository(token) }
                CajaRoute(
                    token, repositorio, ingreso, retiro, onVolver,
                    onCerrarJornada = if (puedeCerrar) {
                        {
                            visitasCierre++
                            enCierre = true
                        }
                    } else {
                        null
                    },
                )
            } else {
                SeccionProvisionalScreen(opcion = destino.opcion, onVolver = onVolver)
            }
        }

        // El cajero pide retiros y ve los suyos (RF-34); el administrador aprueba o rechaza (RF-36).
        Opcion.SOLICITUDES_RETIRO -> {
            val puedeDecidir = puede(destino.rol, Accion.DECIDIR_RETIRO)
            val esCajero = puede(destino.rol, Accion.SOLICITAR_RETIRO) && !puedeDecidir
            val pendiente = remember(contenedor, token, esCajero) {
                token?.takeIf { esCajero }
                    ?.let { contenedor.movimientosCaja.paraCuenta(it, TipoMovimiento.SOLICITUD_RETIRO) }
            }
            if (token != null && (puedeDecidir || pendiente != null)) {
                val caja = remember(contenedor, token) { contenedor.cajaRepository(token) }
                val solicitudes = remember(contenedor, token) { contenedor.solicitudesRetiroRepository(token) }
                SolicitudesRetiroRoute(
                    token, puedeDecidir, caja, solicitudes, pendiente, onVolver,
                    avisosPush = contenedor.avisos.solicitudesRetiro,
                )
            } else {
                SeccionProvisionalScreen(opcion = destino.opcion, onVolver = onVolver)
            }
        }

        else -> SeccionProvisionalScreen(opcion = destino.opcion, onVolver = onVolver)
    }
}

/**
 * Gestión del catálogo del administrador (3.1.1): categorías y productos, con un botón para pasar de
 * una a otra. Cada visita crea ViewModels nuevos (la clave cambia) para que los conteos de productos
 * y la lista se actualicen al volver.
 *
 * Tiempo real: mientras la sección está abierta y la app en primer plano, la conexión STOMP escucha
 * `/topic/catalogo`; cada cambio hecho en otro dispositivo (o una reconexión, que pudo perder eventos)
 * recarga en silencio la lista visible. Al salir de la sección la conexión se detiene.
 */
@Composable
private fun Catalogo(contenedor: ContenedorApp, token: String?, onVolver: () -> Unit) {
    var enProductos by rememberSaveable(token) { mutableStateOf(false) }
    var enHistorial by rememberSaveable(token) { mutableStateOf(false) }
    var visita by rememberSaveable(token) { mutableIntStateOf(0) }
    val inventario: InventarioViewModel = viewModel(
        key = "inventario-$token",
        factory = InventarioViewModel.factory(contenedor.inventarioRepository),
    )

    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val tiempoReal = remember(contenedor) { contenedor.tiempoReal(contexto) }
    DisposableEffect(tiempoReal, ciclo) {
        ciclo.addObserver(tiempoReal) // conecta ya si la app está en primer plano
        onDispose {
            ciclo.removeObserver(tiempoReal)
            tiempoReal.detener()
        }
    }
    val cambios = remember(tiempoReal) {
        merge(
            tiempoReal.eventos.cambiosDeCatalogo(),
            tiempoReal.resincronizar.map { },
            tiempoReal.estado.filter { it.estado == EstadoConexion.CONECTADO }.map { },
        )
    }

    if (enHistorial) {
        BackHandler { enHistorial = false }
        HistorialInventarioRoute(inventario, onVolver = { enHistorial = false })
    } else if (enProductos) {
        BackHandler {
            visita++
            enProductos = false
        }
        val viewModel: ProductosViewModel = viewModel(
            key = "productos-$token-$visita",
            factory = ProductosViewModel.factory(contenedor.catalogoRepository),
        )
        LaunchedEffect(viewModel, cambios) { cambios.onStart { emit(Unit) }.collect { viewModel.recargarEnSilencio() } }
        ProductosRoute(
            viewModel = viewModel,
            inventario = inventario,
            onVerHistorial = { enHistorial = true },
            onVerCategorias = {
                visita++
                enProductos = false
            },
        )
    } else {
        val viewModel: CategoriasViewModel = viewModel(
            key = "categorias-$token-$visita",
            factory = CategoriasViewModel.factory(contenedor.catalogoRepository),
        )
        LaunchedEffect(viewModel, cambios) { cambios.collect { viewModel.recargarEnSilencio() } }
        CategoriasRoute(viewModel = viewModel, onVerProductos = { enProductos = true }, onVolver = onVolver)
    }
}

/**
 * Menú de solo lectura (3.3.1) del administrador, el mesero y el cliente. Con la sección abierta y la
 * app en primer plano escucha `/topic/catalogo`: un cambio de precio, de stock o de disponibilidad en
 * otro dispositivo (o una reconexión, que pudo perder eventos) vuelve a pedir el menú en silencio.
 */
@Composable
private fun MenuSeccion(
    contenedor: ContenedorApp,
    token: String?,
    onVolver: () -> Unit,
    mostrarExistencias: Boolean,
) {
    ConMenuActualizado(contenedor, token) { menu ->
        MenuRoute(viewModel = menu, onVolver = onVolver, mostrarExistencias = mostrarExistencias)
    }
}

@Composable
private fun ConMenuActualizado(
    contenedor: ContenedorApp,
    token: String?,
    contenido: @Composable (MenuViewModel) -> Unit,
) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val tiempoReal = remember(contenedor) { contenedor.tiempoReal(contexto) }
    DisposableEffect(tiempoReal, ciclo) {
        ciclo.addObserver(tiempoReal)
        onDispose {
            ciclo.removeObserver(tiempoReal)
            tiempoReal.detener()
        }
    }
    val cambios = remember(tiempoReal) {
        // CONECTADO solo se publica después del RECEIPT. Releer cubre posibles cambios previos.
        merge(
            tiempoReal.eventos.cambiosDeCatalogo(),
            tiempoReal.resincronizar.map { },
            tiempoReal.estado.filter { it.estado == EstadoConexion.CONECTADO }.map { },
        )
    }
    // La clave evita que otra cuenta, o una visita posterior, herede el menú anterior.
    val visita = rememberSaveable { UUID.randomUUID().toString() }
    val viewModel: MenuViewModel = viewModel(
        key = "menu-$token-$visita",
        factory = MenuViewModel.factory(contenedor.menuRepository),
    )
    LifecycleStartEffect(viewModel) {
        viewModel.reanudarActualizaciones()
        onStopOrDispose { viewModel.pausarActualizaciones() }
    }
    LaunchedEffect(viewModel, cambios) { cambios.collect { viewModel.recargarEnSilencio() } }
    contenido(viewModel)
}

/**
 * Pantalla de cocina (3.3.1 y 5.1.1, RF-26): las comandas activas, que se actualizan solas. Mientras la
 * sección está abierta y la app en primer plano, la conexión STOMP escucha `/topic/comandas`; cada
 * cambio de estado o producto agregado o eliminado vuelve a pedir la lista, y una reconexión (que pudo
 * perder eventos) también. Mientras no hay conexión en vivo, la lista se relee cada 5 s por REST
 * (SCRUM-115), y el indicador de la pantalla lo avisa (RNF-21). Nada de esto requiere tocar la pantalla.
 */
@Composable
private fun CocinaSeccion(rol: Rol, contenedor: ContenedorApp, token: String?, onVolver: () -> Unit) {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val tiempoReal = remember(contenedor) { contenedor.tiempoReal(contexto, Topicos.COMANDAS) }
    DisposableEffect(tiempoReal, ciclo) {
        ciclo.addObserver(tiempoReal)
        onDispose {
            ciclo.removeObserver(tiempoReal)
            tiempoReal.detener()
        }
    }
    val cambios = remember(tiempoReal) {
        // CONECTADO solo se publica después del RECEIPT. Releer cubre posibles cambios previos.
        merge(
            tiempoReal.eventos.cambiosDeCocina(),
            tiempoReal.resincronizar.comoResincronizacion(),
            tiempoReal.estado.filter { it.estado == EstadoConexion.CONECTADO }.comoResincronizacion(),
            tiempoReal.estado.respaldoSinConexion(),
        )
    }
    // Mide cada cambio (SCRUM-93) y escribe una línea por muestra en logcat: `adb logcat -s Cocina`.
    val medidor = remember { MedidorCocina(registro = { Log.i("Cocina", it) }) }
    // La clave evita que otra cuenta, o una visita posterior, herede la lista anterior.
    val visita = rememberSaveable { UUID.randomUUID().toString() }
    val viewModel: CocinaViewModel = viewModel(
        key = "cocina-$token-$visita",
        factory = CocinaViewModel.factory(
            contenedor.cocinaRepository,
            medidor,
            // RF-25: solo cocinero y administrador ven los botones de estado.
            puedeCambiarEstado = puede(rol, Accion.CAMBIAR_ESTADO_PREPARACION),
        ),
    )
    LifecycleStartEffect(viewModel) {
        viewModel.reanudarActualizaciones()
        onStopOrDispose { viewModel.pausarActualizaciones() }
    }
    LaunchedEffect(viewModel, cambios) { cambios.collect { viewModel.alCambiar(it) } }
    CocinaRoute(viewModel = viewModel, conexion = tiempoReal.estado, onVolver = onVolver)
}

/**
 * Mesas y comandas (4.1.1 y 4.2.1): el mapa y el listado diario abren el mismo detalle.
 */
@Composable
private fun MesasYComandasSeccion(rol: Rol, contenedor: ContenedorApp, token: String?, onVolver: () -> Unit) {
    val cambios = cambiosDeComandas(contenedor, token)
    var mesaId by rememberSaveable(token) { mutableStateOf<Long?>(null) }
    var mesaNombre by rememberSaveable(token) { mutableStateOf("") }
    var comandaActivaId by rememberSaveable(token) { mutableStateOf<Long?>(null) }
    var listadoAbierto by rememberSaveable(token) { mutableStateOf(false) }
    var visita by rememberSaveable(token) { mutableIntStateOf(0) }
    val visitaSeccion = rememberSaveable(token) { UUID.randomUUID().toString() }
    val mesas: MesasViewModel = viewModel(
        key = "mesas-$token",
        factory = MesasViewModel.factory(contenedor.comandasRepository),
    )

    val abrirComanda: (Long, String, Long?) -> Unit = { id, nombre, comandaId ->
        visita++
        mesaNombre = nombre
        comandaActivaId = comandaId
        mesaId = id
    }
    val abierta = mesaId
    if (abierta == null && listadoAbierto) {
        val alMapa = {
            listadoAbierto = false
            mesas.recargarEnSilencio()
        }
        ListadoComandasSeccion(
            contenedor = contenedor,
            token = token,
            cambios = cambios,
            onAbrir = { abrirComanda(it.mesaId, it.mesaNombre, it.id) },
            onVolver = alMapa,
        )
    } else if (abierta == null) {
        LaunchedEffect(cambios, mesas) {
            cambios.collect { mesas.alCambiarComandas() }
        }
        MesasRoute(
            viewModel = mesas,
            puedeCrearMesa = puede(rol, Accion.CREAR_MESA),
            puedeCrearComanda = puede(rol, Accion.CREAR_COMANDA),
            onAbrirMesa = { abrirComanda(it.id, it.nombre, it.comandaActivaId) },
            onVerComandasDelDia = { listadoAbierto = true },
            onVolver = onVolver,
        )
    } else {
        val comanda: ComandaViewModel = viewModel(
            key = "comanda-$token-$visitaSeccion-$abierta-$visita",
            factory = ComandaViewModel.factory(
                abierta, mesaNombre, contenedor.menuRepository, contenedor.comandasRepository, comandaActivaId,
            ),
        )
        val cerrarDetalle = {
            mesaId = null
            comandaActivaId = null
            if (!listadoAbierto) mesas.recargarEnSilencio()
        }
        val estado by comanda.estado.collectAsStateWithLifecycle()
        LaunchedEffect(cambios, comanda) {
            cambios.collect { comanda.alCambiarComanda(it) }
        }
        LaunchedEffect(estado.guardada?.id) {
            estado.guardada?.let { comandaActivaId = it.id }
        }
        BackHandler {
            if (!estado.operacionEnCurso) {
                when {
                    estado.paso == PasoComanda.RESUMEN -> comanda.seguirEditando()
                    estado.agregandoAGuardada -> comanda.descartarAgregado()
                    else -> cerrarDetalle()
                }
            }
        }
        ComandaRoute(viewModel = comanda, onVolver = cerrarDetalle, desdeListado = listadoAbierto)
    }
}

@Composable
private fun cambiosDeComandas(contenedor: ContenedorApp, token: String?): Flow<Long?> {
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val tiempoReal = remember(contenedor, token) { contenedor.tiempoReal(contexto, Topicos.COMANDAS) }
    DisposableEffect(tiempoReal, ciclo) {
        ciclo.addObserver(tiempoReal)
        onDispose {
            ciclo.removeObserver(tiempoReal)
            tiempoReal.detener()
        }
    }
    // Una reconexión o un salto de secuencia pueden haber ocultado cambios de cualquier comanda.
    return remember(tiempoReal) {
        merge(
            tiempoReal.eventos.filter { it.tipo.startsWith("COMANDA_") }.map { it.comanda()?.comandaId },
            tiempoReal.resincronizar.map { null },
            tiempoReal.estado.filter { it.estado == EstadoConexion.CONECTADO }.map { null },
        )
    }
}

@Composable
private fun ListadoComandasSeccion(
    contenedor: ContenedorApp,
    token: String?,
    cambios: Flow<Long?>,
    onAbrir: (ComandaResumen) -> Unit,
    onVolver: () -> Unit,
) {
    val viewModel: ListadoComandasViewModel = viewModel(
        key = "comandas-del-dia-$token",
        factory = ListadoComandasViewModel.factory(contenedor.comandasRepository),
    )
    LifecycleStartEffect(viewModel) {
        viewModel.reanudar()
        onStopOrDispose { viewModel.pausar() }
    }
    LaunchedEffect(cambios, viewModel) {
        cambios.collect { viewModel.recargarComandas() }
    }
    val cerrar = {
        viewModel.cerrar()
        onVolver()
    }
    BackHandler(onBack = cerrar)
    ListadoComandasRoute(viewModel, onAbrir, cerrar)
}
