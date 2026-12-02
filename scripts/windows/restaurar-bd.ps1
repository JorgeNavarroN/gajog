<#
.SYNOPSIS
  GAJOG TKD - Restaura un respaldo en la base de datos.
.DESCRIPTION
  Acepta los respaldos del script (manual_*.sql.zip) y los de la aplicación
  (gajog_*.sql.gz). ¡Reemplaza los datos actuales! Pide confirmación.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\windows\restaurar-bd.ps1 -Archivo backups\gajog_20261130_020000.sql.gz
#>
param(
    [Parameter(Mandatory = $true)][string]$Archivo
)
. "$PSScriptRoot\comun.ps1"

try {
    $ruta = (Resolve-Path $Archivo).Path
    $bd = Leer-ConexionBD
    $mysql = Buscar-ProgramaMySQL 'mysql'

    Write-Host "Se reemplazarán los datos de la base '$($bd.Base)' en $($bd.Servidor) con:" -ForegroundColor Yellow
    Write-Host "  $ruta" -ForegroundColor Yellow
    $respuesta = Read-Host 'Escribe SI para continuar'
    if ($respuesta -ne 'SI') { Write-Host 'Cancelado.'; exit 0 }

    # Descomprimir a un .sql temporal
    $temporal = Join-Path $env:TEMP ("gajog_restaurar_{0}.sql" -f (Get-Date -Format 'yyyyMMddHHmmss'))
    if ($ruta.EndsWith('.zip')) {
        $dir = Join-Path $env:TEMP 'gajog_restaurar'
        Expand-Archive -Path $ruta -DestinationPath $dir -Force
        Move-Item (Get-ChildItem $dir -Filter *.sql | Select-Object -First 1).FullName $temporal -Force
    } elseif ($ruta.EndsWith('.gz')) {
        $entrada = [IO.File]::OpenRead($ruta)
        $gzip = New-Object IO.Compression.GZipStream($entrada, [IO.Compression.CompressionMode]::Decompress)
        $salida = [IO.File]::Create($temporal)
        $gzip.CopyTo($salida); $salida.Close(); $gzip.Close(); $entrada.Close()
    } else {
        Copy-Item $ruta $temporal
    }

    Escribir-Log 'WARN' "RESTAURACION iniciada base=$($bd.Base) archivo=$(Split-Path $ruta -Leaf)"
    $argumentos = @("--host=$($bd.Servidor)", "--port=$($bd.Puerto)", "--user=$($bd.Usuario)", '--default-character-set=utf8mb4')
    if ($bd.EsNube) { $argumentos += '--ssl-mode=REQUIRED' }
    $argumentos += $bd.Base
    $env:MYSQL_PWD = $bd.Clave
    $ErrorActionPreference = 'Continue'
    Get-Content $temporal -Raw -Encoding UTF8 | & $mysql @argumentos
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item $temporal -ErrorAction SilentlyContinue
    if ($codigo -ne 0) { throw "mysql terminó con código $codigo" }
    Escribir-Log 'INFO' "RESTAURACION_OK base=$($bd.Base) archivo=$(Split-Path $ruta -Leaf)"
}
catch {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    Escribir-Log 'ERROR' "RESTAURACION_FALLIDA $($_.Exception.Message)"
    exit 1
}
