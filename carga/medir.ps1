<#
.SYNOPSIS
  Mide cuántas personas pueden usar la app a la vez y cuánto tarda cada pantalla.
.DESCRIPTION
  Usa una base aparte (cacaodb_carga) con datos inventados, la base 2 de Redis y un backend
  propio en el puerto 8090 en modo producción. No toca cacaodb ni el backend del 8080.
  Nunca apunta a un servidor remoto. La base queda creada para repetir la medición;
  con -Borrar se elimina al terminar.
  Todo corre en este equipo: demasiada carga lo deja sin memoria y bloquea Docker. Por eso hay un
  tope de personas y la medición se corta sola si queda poca memoria libre.
  Antes: docker compose up -d y mvn package -DskipTests.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File carga\medir.ps1 -Usuarios '100,300'
#>
param(
    [ValidatePattern('^\d+(,\d+)*$')][string]$Usuarios = '100,300',
    [ValidatePattern('^\d+s$')][string]$Duracion = '25s',
    [string]$Memoria = '512m',
    [string]$Contenedor = 'cacaoscan-postgres',
    [switch]$Borrar
)
. (Join-Path $PSScriptRoot '..\scripts\_comun.ps1')
# Como texto: con -File, PowerShell leería 100,300 como el número 100300
$niveles = @($Usuarios -split ',' | ForEach-Object { [int]$_ })
if ($niveles | Where-Object { $_ -lt 10 -or $_ -gt 600 }) { throw 'Usa entre 10 y 600 personas por medición.' }
$base = 'cacaodb_carga'
$puerto = 8090
$jar = Get-ChildItem (Join-Path $PSScriptRoot '..\target') -Filter 'cacao-backend-app-*.jar' -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jar) { throw 'Falta el programa compilado: ejecuta mvn package -DskipTests.' }
if (Get-NetTCPConnection -LocalPort $puerto -State Listen -ErrorAction SilentlyContinue) { throw "El puerto $puerto está ocupado." }

# En Windows el java del PATH puede ser un lanzador que abre otro proceso: hace falta el real para medirlo y cerrarlo
$ErrorActionPreference = 'Continue'
$propiedades = (& java -XshowSettings:properties -version 2>&1 | Out-String)
$ErrorActionPreference = 'Stop'
if ($propiedades -notmatch 'java\.home = (.+)') { throw 'No se encontró Java.' }
$ejecutable = Join-Path $Matches[1].Trim() 'bin/java'

function Get-MemoriaLibre { [int]((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1KB) }
if ((Get-MemoriaLibre) -lt 3000) { throw "Hay $(Get-MemoriaLibre) MB de memoria libre y hacen falta 3000: cierra programas antes de medir." }

$db = Get-DatosBase $Contenedor
function Invoke-Sql([string]$En, [string]$Sql) { Invoke-Contenedor $Contenedor @('psql', '-U', $db.Usuario, '-d', $En, '-v', 'ON_ERROR_STOP=1', '-Atc', $Sql) }
$nueva = -not (Invoke-Sql 'postgres' "select 1 from pg_database where datname = '$base'")
if ($nueva) { Invoke-Contenedor $Contenedor @('createdb', '-U', $db.Usuario, $base) | Out-Null }

$tmp = Join-Path ([IO.Path]::GetTempPath()) "carga_$PID"
New-Item -ItemType Directory $tmp | Out-Null
$clave = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$entorno = @{
    SPRING_PROFILES_ACTIVE = ''; DB_NAME = $base; DB_USER = $db.Usuario; SERVER_PORT = "$puerto"
    DB_PASSWORD = (Invoke-Contenedor $Contenedor @('printenv', 'POSTGRES_PASSWORD')).Trim()
    JWT_SECRET = $clave; SPRING_DATA_REDIS_DATABASE = '2'; UPLOADS_DIR = $tmp
    ML_SERVICE_URL = 'http://localhost:9'; ML_SERVICE_API_KEY = 'carga'
}
$previo = @{}
foreach ($k in $entorno.Keys) { $previo[$k] = [Environment]::GetEnvironmentVariable($k); [Environment]::SetEnvironmentVariable($k, $entorno[$k]) }
$java = $null
function Invoke-K6([int]$Personas, [string]$Tiempo) {
    # 0 = cumple, 99 = se superó un umbral; cualquier otra cosa es un fallo
    $nombre = "carga-k6-$PID"
    $k6 = Start-Process docker -PassThru -WindowStyle Hidden -RedirectStandardOutput "$tmp\k6.txt" -RedirectStandardError "$tmp\k6_error.txt" -ArgumentList @(
        'run', '--rm', '--name', $nombre, '--memory', '1g', '--cpus', '3', '-v', "`"${PSScriptRoot}:/carga:ro`"",
        '-e', "API=http://host.docker.internal:$puerto/api/v1", '-e', "JWT_SECRET=$clave", '-e', "USUARIOS=$Personas", '-e', "DURACION=$Tiempo",
        'grafana/k6', 'run', '--no-color', '/carga/escenario.js')
    $null = $k6.Handle
    $fin = (Get-Date).AddSeconds([int]$Tiempo.TrimEnd('s') + 45)
    while (-not $k6.WaitForExit(1000)) {
        $libre = Get-MemoriaLibre
        if ($libre -lt 1200 -or (Get-Date) -gt $fin) {
            $java.Kill()
            Start-Process docker -ArgumentList 'rm', '-f', $nombre -WindowStyle Hidden
            $k6.Kill()
            $avance = (Get-Content "$tmp\k6_error.txt", "$tmp\k6.txt" -Tail 6 -Encoding UTF8) -join "`n"
            throw "Medición cortada con $Personas personas: quedaban $libre MB de memoria libre o k6 no terminaba. Último avance:`n$avance"
        }
    }
    if ($k6.ExitCode -notin 0, 99) { throw "k6 falló ($($k6.ExitCode)): $(Get-Content "$tmp\k6_error.txt" -Tail 5)" }
    $k6.ExitCode
}
try {
    $java = Start-Process $ejecutable -ArgumentList "-Xmx$Memoria", '-jar', "`"$($jar.FullName)`"" -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput "$tmp\backend.log" -RedirectStandardError "$tmp\error.log"
    $limite = (Get-Date).AddSeconds(60)
    while (-not (Select-String -Path "$tmp\backend.log" -Pattern 'Started BackendApplication' -Quiet)) {
        if ($java.HasExited -or (Get-Date) -gt $limite) { throw "El backend no arrancó:`n$((Get-Content "$tmp\backend.log" -Tail 15) -join "`n")" }
        Start-Sleep -Milliseconds 500
    }
    if ((Invoke-Sql $base "select count(*) from usuarios where email like '%@carga.test'") -eq '0') {
        Write-Output 'Creando datos inventados...'
        & docker cp -q (Join-Path $PSScriptRoot 'semilla.sql') "${Contenedor}:/tmp/semilla_carga.sql"
        Invoke-Contenedor $Contenedor @('psql', '-q', '-1', '-U', $db.Usuario, '-d', $base, '-v', 'ON_ERROR_STOP=1', '-f', '/tmp/semilla_carga.sql') | Out-Null
    }

    $primero = $true
    foreach ($n in $niveles) {
        # Una pasada corta sin contar: Java va lento hasta que optimiza el código que más usa
        $pasadas = @(@{ Personas = $n; Tiempo = $Duracion; Cuenta = $true })
        if ($primero) { $pasadas = @(@{ Personas = 50; Tiempo = '8s'; Cuenta = $false }) + $pasadas }
        $primero = $false
        foreach ($p in $pasadas) {
            if ($p.Cuenta) { Invoke-Sql $base 'select pg_stat_reset()' | Out-Null; $cpu0 = $java.TotalProcessorTime; $t0 = Get-Date }
            $codigo = Invoke-K6 $p.Personas $p.Tiempo
            if ($p.Cuenta) {
                # Solo la tabla: antes va el avance de k6
                $texto = Get-Content "$tmp\k6.txt" -Encoding UTF8 -Raw
                $tabla = $texto.Substring([math]::Max(0, $texto.LastIndexOf("$($p.Personas) personas a la vez")))
                ($tabla -split '\r?\nrunning ')[0].TrimEnd()
                $java.Refresh()
                $cpu = ($java.TotalProcessorTime - $cpu0).TotalSeconds / ((Get-Date) - $t0).TotalSeconds
                'Backend: {0:N1} procesadores, {1:N0} MB. {2}' -f $cpu, ($java.WorkingSet64 / 1MB), $(if ($codigo) { 'NO cumple: p95 < 500 ms y menos del 1 % de errores.' } else { 'Cumple: p95 < 500 ms y menos del 1 % de errores.' })
            }
        }
    }
    'Tablas con más filas leídas sin índice en la última medición:'
    Invoke-Sql $base 'select relname, seq_scan, seq_tup_read from pg_stat_user_tables where seq_tup_read > 100000 order by 3 desc limit 6' | ForEach-Object { "  $_" }
    $errores = @(Select-String -Path "$tmp\backend.log" -Pattern ' ERROR ')
    if ($errores) { "$($errores.Count) errores en el backend. Primero: $($errores[0].Line)" }
} finally {
    if ($java -and -not $java.HasExited) { $java.Kill(); $java.WaitForExit() }
    foreach ($k in $previo.Keys) { [Environment]::SetEnvironmentVariable($k, $previo[$k]) }
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
    if ($Borrar) { Invoke-Contenedor $Contenedor @('dropdb', '-U', $db.Usuario, $base) | Out-Null; "Base $base eliminada." }
}
