<#
.SYNOPSIS
  Copia de seguridad de la base de datos y de las fotos.
.DESCRIPTION
  Crea <Destino>\cultivia_<fecha>\ con base.dump, fotos.zip y resumen.json (filas por tabla y
  huella de cada archivo). Se puede hacer con la aplicación en uso. Solo lee los datos.
  Conserva las últimas copias y borra las más antiguas que creó este mismo script.
  Contiene datos personales: guarda las copias en un lugar privado, fuera del repositorio.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\respaldo.ps1 -Destino D:\Respaldos
#>
param(
    [string]$Destino = (Join-Path $HOME 'CultivIA-respaldos'),
    [string]$Fotos = (Join-Path $PSScriptRoot '..\uploads'),
    [string]$Contenedor = 'cacaoscan-postgres',
    [ValidateRange(1, 1000)][int]$Conservar = 14
)
. (Join-Path $PSScriptRoot '_comun.ps1')
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem

$db = Get-DatosBase $Contenedor
New-Item -ItemType Directory -Force -Path $Destino | Out-Null
$Destino = (Resolve-Path $Destino).Path
$nombre = 'cultivia_' + (Get-Date -Format 'yyyyMMdd_HHmmss')
# Se arma con otro nombre: si algo falla, nunca queda una copia a medias que parezca buena
$temporal = Join-Path $Destino "$nombre.incompleto"
New-Item -ItemType Directory -Path $temporal | Out-Null
$enContenedor = "/tmp/$nombre.dump"

try {
    # Primero la base y luego las fotos: así toda foto que la base menciona está en la copia
    $filas = Get-Filas $Contenedor $db.Usuario $db.Base
    Invoke-Contenedor $Contenedor @('pg_dump', '-U', $db.Usuario, '-Fc', '-f', $enContenedor, $db.Base) | Out-Null
    Invoke-Contenedor $Contenedor @('pg_restore', '-l', $enContenedor) | Out-Null  # ¿se puede leer?
    $dump = Join-Path $temporal 'base.dump'
    & docker cp -q "${Contenedor}:$enContenedor" $dump
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo sacar la copia del contenedor.' }

    $zip = Join-Path $temporal 'fotos.zip'
    $nFotos = 0
    $archivo = [IO.Compression.ZipFile]::Open($zip, 'Create')
    try {
        if (Test-Path $Fotos) {
            $raiz = (Resolve-Path $Fotos).Path.TrimEnd('\', '/')
            foreach ($f in (Get-ChildItem -LiteralPath $raiz -Recurse -File)) {
                $relativa = $f.FullName.Substring($raiz.Length + 1).Replace('\', '/')
                if ($relativa.StartsWith('miniaturas/')) { continue }  # se regeneran solas
                [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archivo, $f.FullName, $relativa, 'Fastest') | Out-Null
                $nFotos++
            }
        }
    } finally { $archivo.Dispose() }

    [ordered]@{
        fecha = (Get-Date).ToString('o')
        base = $db.Base
        filas = $filas
        fotos = $nFotos
        sha256 = [ordered]@{
            'base.dump' = (Get-FileHash $dump -Algorithm SHA256).Hash
            'fotos.zip' = (Get-FileHash $zip -Algorithm SHA256).Hash
        }
    } | ConvertTo-Json -Depth 4 | Out-File (Join-Path $temporal 'resumen.json') -Encoding utf8

    Rename-Item $temporal $nombre
} catch {
    Remove-Item $temporal -Recurse -Force -ErrorAction SilentlyContinue
    throw
} finally {
    & docker exec $Contenedor rm -f $enContenedor
}

$total = ($filas.Values | Measure-Object -Sum).Sum
$mb = [math]::Round((Get-ChildItem (Join-Path $Destino $nombre) | Measure-Object Length -Sum).Sum / 1MB, 1)
Write-Output "Copia creada: $(Join-Path $Destino $nombre) ($total filas, $nFotos fotos, $mb MB)"

# Solo se borran carpetas con el nombre exacto que pone este script
Get-ChildItem -LiteralPath $Destino -Directory | Where-Object Name -Match '^cultivia_\d{8}_\d{6}$' |
    Sort-Object Name -Descending | Select-Object -Skip $Conservar | ForEach-Object {
        Remove-Item -LiteralPath $_.FullName -Recurse -Force
        Write-Output "Copia antigua borrada: $($_.Name)"
    }
