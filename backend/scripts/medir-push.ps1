<#
Medición del aviso push de solicitudes de retiro en un teléfono real (entregable 6.3.2, SCRUM-171).

Inicia sesión como cajero y envía solicitudes de retiro de prueba, una cada -PausaSegundos, contra el
backend REAL. Por cada una escribe la hora de registro devuelta por el servidor (milisegundos UTC).
Esa hora se compara con la hora en que la app publica el aviso en el teléfono del
administrador (ver docs/medicion-push.md). Al final guarda las horas en un CSV como evidencia.

Con -Rechazar, al terminar el administrador rechaza las solicitudes de prueba: no queda ninguna
pendiente y el saldo de la caja no cambia.

Requisitos: backend con FCM_CREDENCIALES configurada; el teléfono del administrador con la app
instalada, sesión iniciada al menos una vez (registra el teléfono) y notificaciones permitidas.

Uso (desde la carpeta backend, en PowerShell):
  .\scripts\medir-push.ps1 -CorreoCajero cajero@appresso.test -ClaveCajero "..." `
      -CorreoAdmin admin@appresso.test -ClaveAdmin "..." -Cantidad 100 -PausaSegundos 6 -Rechazar
#>
param(
    [Parameter(Mandatory = $true)] [string] $CorreoCajero,
    [Parameter(Mandatory = $true)] [string] $ClaveCajero,
    [string] $CorreoAdmin,
    [string] $ClaveAdmin,
    [ValidateRange(1, 10000)] [int] $Cantidad = 100,
    [ValidateRange(0, 3600)] [int] $PausaSegundos = 6,
    [switch] $Rechazar,
    [string] $UrlBase = 'http://localhost:8080',
    [string] $Salida = 'medicion-push.csv'
)

$ErrorActionPreference = 'Stop'

function Iniciar-Sesion([string] $correo, [string] $clave) {
    $cuerpo = @{ identificador = $correo; contrasena = $clave } | ConvertTo-Json
    try {
        return (Invoke-RestMethod -Uri "$UrlBase/api/auth/login" -Method Post -ContentType 'application/json; charset=utf-8' -Body $cuerpo).token
    } catch {
        Write-Host "No se pudo iniciar sesión con $correo. Revisa la contraseña y que el backend esté encendido." -ForegroundColor Red
        exit 1
    }
}

if ($Rechazar -and (-not $CorreoAdmin -or -not $ClaveAdmin)) {
    Write-Host 'Para -Rechazar hacen falta -CorreoAdmin y -ClaveAdmin.' -ForegroundColor Red
    exit 1
}

$tokenCajero = Iniciar-Sesion $CorreoCajero $ClaveCajero
$resultados = @()

Write-Host "Enviando $Cantidad solicitudes, una cada $PausaSegundos s. Anota cuándo aparece cada aviso en el teléfono."
for ($i = 1; $i -le $Cantidad; $i++) {
    $cuerpo = @{
        valor = '1000'
        motivo = "Medición push $i"
        identificadorOperacion = [guid]::NewGuid().ToString()
    } | ConvertTo-Json
    $r = Invoke-RestMethod -Uri "$UrlBase/api/solicitudes-retiro" -Method Post -ContentType 'application/json; charset=utf-8' `
        -Headers @{ Authorization = "Bearer $tokenCajero" } -Body $cuerpo
    $registrada = if ($r.fechaSolicitud -is [string]) {
        [DateTimeOffset]::Parse($r.fechaSolicitud, [Globalization.CultureInfo]::InvariantCulture)
    } else {
        [DateTimeOffset]$r.fechaSolicitud
    }
    $resultados += [pscustomobject]@{
        Numero = $i
        SolicitudId = $r.id
        Motivo = $r.motivo
        RegistradaMs = $registrada.ToUnixTimeMilliseconds()
        RegistradaHora = $registrada.ToUniversalTime().ToString('HH:mm:ss.fff')
        LlegoMs = ''
        DemoraMs = ''
        Cumple = ''
    }
    Write-Host ("{0,3}. Solicitud {1} registrada a las {2} UTC ({3} ms)" -f $i, $r.id, $registrada.ToUniversalTime().ToString('HH:mm:ss.fff'), $registrada.ToUnixTimeMilliseconds())
    if ($i -lt $Cantidad) { Start-Sleep -Seconds $PausaSegundos }
}

$resultados | Export-Csv -Path $Salida -NoTypeInformation -Encoding UTF8
Write-Host ''
Write-Host "Horas guardadas en $Salida. Completa LlegoMs con la hora de llegada de cada aviso (docs/medicion-push.md)."

if ($Rechazar) {
    $tokenAdmin = Iniciar-Sesion $CorreoAdmin $ClaveAdmin
    foreach ($s in $resultados) {
        try {
            Invoke-RestMethod -Uri "$UrlBase/api/solicitudes-retiro/$($s.SolicitudId)/decision" -Method Patch `
                -ContentType 'application/json; charset=utf-8' -Headers @{ Authorization = "Bearer $tokenAdmin" } `
                -Body '{"decision":"RECHAZADA"}' | Out-Null
        } catch {
            if ($_.Exception.Response.StatusCode -ne 409) { throw }
            Write-Host "La solicitud $($s.SolicitudId) ya estaba resuelta; se deja como está."
        }
    }
    Write-Host 'Las solicitudes de prueba pendientes quedaron rechazadas.'
}
