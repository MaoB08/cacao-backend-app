# Funciones compartidas por los scripts de respaldo. No se ejecuta solo.
$ErrorActionPreference = 'Stop'

function Invoke-Contenedor {
    # Ejecuta algo dentro del contenedor de PostgreSQL y falla si el comando falla
    param([string]$Contenedor, [string[]]$Comando)
    $salida = & docker exec $Contenedor @Comando
    if ($LASTEXITCODE -ne 0) { throw "Fallo dentro de ${Contenedor}: $($Comando[0])" }
    $salida
}

function Get-DatosBase {
    param([string]$Contenedor)
    @{
        Usuario = (Invoke-Contenedor $Contenedor @('printenv', 'POSTGRES_USER')).Trim()
        Base    = (Invoke-Contenedor $Contenedor @('printenv', 'POSTGRES_DB')).Trim()
    }
}

function Get-Filas {
    # Tabla -> número de filas, para comprobar que una copia quedó completa
    param([string]$Contenedor, [string]$Usuario, [string]$Base)
    $sql = "select table_name || '=' || (xpath('/row/n/text()', query_to_xml(format('select count(*) as n from public.%I', table_name), false, true, '')))[1]::text " +
           "from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' order by 1"
    $filas = [ordered]@{}
    foreach ($linea in (Invoke-Contenedor $Contenedor @('psql', '-U', $Usuario, '-d', $Base, '-Atc', $sql))) {
        $tabla, $n = $linea -split '=', 2
        $filas[$tabla] = [int]$n
    }
    $filas
}
