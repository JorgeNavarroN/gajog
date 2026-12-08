param(
    [Parameter(Mandatory = $true)][string]$Archivo
)
. "$PSScriptRoot\comun.ps1"

$claveAnterior = $env:MYSQL_PWD
$codificacionAnterior = $global:OutputEncoding
$directorioTemporal = $null
try {
    $ruta = (Resolve-Path -LiteralPath $Archivo).Path
    $bd = Leer-ConexionBD
    $mysql = Buscar-ProgramaMySQL 'mysql'

    Write-Host "Se reemplazarán los datos de la base '$($bd.Base)' en $($bd.Servidor) con:" -ForegroundColor Yellow
    Write-Host "  $ruta" -ForegroundColor Yellow
    $respuesta = Read-Host 'Escribe SI para continuar'
    if ($respuesta -ne 'SI') { Write-Host 'Cancelado.'; exit 0 }

    $directorioTemporal = Join-Path ([IO.Path]::GetTempPath()) ('gajog_restaurar_' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $directorioTemporal | Out-Null
    $temporal = Join-Path $directorioTemporal 'restaurar.sql'
    if ($ruta.EndsWith('.zip', [StringComparison]::OrdinalIgnoreCase)) {
        Expand-Archive -LiteralPath $ruta -DestinationPath $directorioTemporal
        $archivos = @(Get-ChildItem -LiteralPath $directorioTemporal -Filter '*.sql' -File)
        if ($archivos.Count -ne 1) { throw 'El respaldo ZIP debe contener un solo archivo SQL.' }
        $temporal = $archivos[0].FullName
    } elseif ($ruta.EndsWith('.gz', [StringComparison]::OrdinalIgnoreCase)) {
        $entrada = [IO.File]::OpenRead($ruta)
        try {
            $gzip = New-Object IO.Compression.GZipStream($entrada, [IO.Compression.CompressionMode]::Decompress)
            try {
                $salida = [IO.File]::Create($temporal)
                try { $gzip.CopyTo($salida) } finally { $salida.Dispose() }
            } finally { $gzip.Dispose() }
        } finally { $entrada.Dispose() }
    } else {
        Copy-Item -LiteralPath $ruta -Destination $temporal
    }

    Escribir-Log 'WARN' "RESTAURACION iniciada base=$($bd.Base) archivo=$(Split-Path $ruta -Leaf)"
    $argumentos = @("--host=$($bd.Servidor)", "--port=$($bd.Puerto)", "--user=$($bd.Usuario)", '--default-character-set=utf8mb4')
    if ($bd.EsNube) { $argumentos += '--ssl-mode=REQUIRED' }
    $argumentos += $bd.Base
    $env:MYSQL_PWD = $bd.Clave
    # Windows PowerShell 5.1 usa ASCII al enviar texto a programas externos.
    $global:OutputEncoding = New-Object Text.UTF8Encoding($false)
    $ErrorActionPreference = 'Continue'
    Get-Content -LiteralPath $temporal -Raw -Encoding UTF8 | & $mysql @argumentos
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0) { throw "mysql terminó con código $codigo" }
    Escribir-Log 'INFO' "RESTAURACION_OK base=$($bd.Base) archivo=$(Split-Path $ruta -Leaf)"
}
catch {
    Escribir-Log 'ERROR' "RESTAURACION_FALLIDA $($_.Exception.Message)"
    exit 1
}
finally {
    $global:OutputEncoding = $codificacionAnterior
    if ($null -eq $claveAnterior) {
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    } else {
        $env:MYSQL_PWD = $claveAnterior
    }
    if ($directorioTemporal -and (Test-Path -LiteralPath $directorioTemporal)) {
        Remove-Item -LiteralPath $directorioTemporal -Recurse -Force
    }
}
