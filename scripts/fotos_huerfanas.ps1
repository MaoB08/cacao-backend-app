<#
.SYNOPSIS
  Busca fotos en uploads que ningún registro de la base menciona.
.DESCRIPTION
  Sin -Mover solo informa. Con -Mover las aparta a otra carpeta conservando la ruta, para poder
  devolverlas; este script nunca borra. Ignora las recientes porque un diagnóstico hecho sin
  señal puede llegar días después que su foto.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\fotos_huerfanas.ps1
#>
param(
    [string]$Fotos = (Join-Path $PSScriptRoot '..\uploads'),
    [string]$Contenedor = 'cacaoscan-postgres',
    [string]$Base,
    [ValidateRange(0, 3650)][int]$Dias = 60,
    [string]$Mover
)
. (Join-Path $PSScriptRoot '_comun.ps1')

$db = Get-DatosBase $Contenedor
if (-not $Base) { $Base = $db.Base }
$sql = 'select imagen_url from diagnosticos union select imagen_url from visita_imagenes union select id::text from visita_imagenes ' +
       'union select imagen_url from detecciones_georeferenciadas union select foto_perfil_url from usuarios union select foto_perfil_url from expertos'
$mencionadas = (Invoke-Contenedor $Contenedor @('psql', '-U', $db.Usuario, '-d', $Base, '-Atc', $sql)) -join "`n"
if (-not $mencionadas) { throw "La base $Base no menciona ninguna foto: parece la base equivocada." }

$raiz = (Resolve-Path $Fotos).Path.TrimEnd('\', '/')
$limite = (Get-Date).AddDays(-$Dias)
$recientes = 0
$huerfanas = @(Get-ChildItem -LiteralPath $raiz -Recurse -File | Where-Object {
    if ($_.FullName.Substring($raiz.Length + 1) -match '^miniaturas[\\/]') { return $false }
    if ($mencionadas.Contains($_.BaseName)) { return $false }
    if ($_.LastWriteTime -gt $limite) { $script:recientes++; return $false }
    $true
})

$kb = [math]::Round(($huerfanas | Measure-Object Length -Sum).Sum / 1KB)
Write-Output "$($huerfanas.Count) fotos sin registro ($kb KB). Otras $recientes tienen menos de $Dias días y no se cuentan."
foreach ($f in $huerfanas) {
    $relativa = $f.FullName.Substring($raiz.Length + 1)
    Write-Output ('  {0:yyyy-MM-dd} {1,8} bytes  {2}' -f $f.LastWriteTime, $f.Length, $relativa)
    if ($Mover) {
        $destino = Join-Path $Mover $relativa
        New-Item -ItemType Directory -Force -Path (Split-Path $destino) | Out-Null
        Move-Item -LiteralPath $f.FullName -Destination $destino
    }
}
if ($Mover -and $huerfanas) { Write-Output "Apartadas en $Mover. Para deshacerlo, devuélvelas a $raiz." }
