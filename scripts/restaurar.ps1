<#
.SYNOPSIS
  Restaura una copia en una base NUEVA y comprueba que está completa.
.DESCRIPTION
  Nunca escribe sobre una base ni una carpeta de fotos que ya exista. Sirve para ensayar la
  recuperación sin tocar nada y para recuperar de verdad: después se apunta el backend a lo
  restaurado con DB_NAME y UPLOADS_DIR.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\restaurar.ps1 -Respaldo D:\Respaldos\cultivia_20261217_210000 -FotosDestino D:\uploads_restauradas
#>
param(
    [Parameter(Mandatory)][string]$Respaldo,
    [ValidatePattern('^[a-z][a-z0-9_]{0,50}$')][string]$BaseDestino = 'cacaodb_restaurada',
    [string]$FotosDestino,
    [string]$Contenedor = 'cacaoscan-postgres'
)
. (Join-Path $PSScriptRoot '_comun.ps1')
Add-Type -AssemblyName System.IO.Compression.FileSystem

$Respaldo = (Resolve-Path $Respaldo).Path
$resumen = Get-Content (Join-Path $Respaldo 'resumen.json') -Raw -Encoding utf8 | ConvertFrom-Json
foreach ($a in 'base.dump', 'fotos.zip') {
    if ((Get-FileHash (Join-Path $Respaldo $a) -Algorithm SHA256).Hash -ne $resumen.sha256.$a) {
        throw "$a está dañado: no coincide con su huella. Usa otra copia."
    }
}

$db = Get-DatosBase $Contenedor
if (Invoke-Contenedor $Contenedor @('psql', '-U', $db.Usuario, '-d', 'postgres', '-Atc', "select 1 from pg_database where datname = '$BaseDestino'")) {
    throw "La base $BaseDestino ya existe y no se toca. Elige otro nombre con -BaseDestino."
}
if ($FotosDestino -and (Test-Path $FotosDestino)) { throw "La carpeta $FotosDestino ya existe y no se toca." }

$enContenedor = "/tmp/restaurar_$BaseDestino.dump"
try {
    & docker cp -q (Join-Path $Respaldo 'base.dump') "${Contenedor}:$enContenedor"
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo llevar la copia al contenedor.' }
    Invoke-Contenedor $Contenedor @('createdb', '-U', $db.Usuario, '-T', 'template0', $BaseDestino) | Out-Null
    Invoke-Contenedor $Contenedor @('pg_restore', '-U', $db.Usuario, '-d', $BaseDestino, '--exit-on-error', $enContenedor) | Out-Null
} finally {
    & docker exec -u root $Contenedor rm -f $enContenedor
}

$filas = Get-Filas $Contenedor $db.Usuario $BaseDestino
$distintas = @($resumen.filas.PSObject.Properties | Where-Object { $filas[$_.Name] -ne $_.Value })
if ($FotosDestino) {
    [IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $Respaldo 'fotos.zip'), $FotosDestino)
    $n = @(Get-ChildItem -LiteralPath $FotosDestino -Recurse -File).Count
    if ($n -ne $resumen.fotos) { throw "Se esperaban $($resumen.fotos) fotos y hay $n." }
}

Write-Output "Restaurado en la base $BaseDestino ($(($filas.Values | Measure-Object -Sum).Sum) filas)."
if ($distintas) {
    # Normal si alguien usaba la app mientras se hacía la copia
    Write-Warning 'Estas tablas difieren del conteo tomado justo antes de la copia:'
    $distintas | ForEach-Object { Write-Warning "  $($_.Name): $($_.Value) -> $($filas[$_.Name])" }
} else { Write-Output 'Comprobado: todas las tablas tienen las mismas filas que el original.' }
