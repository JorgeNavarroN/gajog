param(
    [switch]$Programar,
    [string]$Restaurar,
    [string]$Configuracion,
    [string]$Mysqldump,
    [ValidateRange(1, 365)][int]$DiasRetencion = 1
)
$ErrorActionPreference = 'Stop'
$Proyecto = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$CarpetaLogs = Join-Path $Proyecto 'logs'
New-Item -ItemType Directory -Force $CarpetaLogs | Out-Null
$LogMantenimiento = Join-Path $CarpetaLogs 'mantenimiento.log'

# Escribe en pantalla y en logs/mantenimiento.log con el mismo formato de la app
function Escribir-Log([string]$Nivel, [string]$Mensaje) {
    $linea = '{0} | {1,-5} | script | {2} | {3}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss.fff'), $Nivel, $env:USERNAME, $Mensaje
    Add-Content -Path $LogMantenimiento -Value $linea -Encoding UTF8
    switch ($Nivel) {
        'ERROR' { Write-Host $linea -ForegroundColor Red }
        'WARN'  { Write-Host $linea -ForegroundColor Yellow }
        default { Write-Host $linea -ForegroundColor Green }
    }
}

# Lee los datos de conexión: primero variables de entorno, luego application-local.properties
function Leer-ConexionBD {
    $props = @{}
    $archivo = $Configuracion
    if (!$archivo) {
        $archivo = @(
            (Join-Path $Proyecto '.vscode\gajog-tidb-local.properties'),
            (Join-Path $Proyecto 'src\main\resources\application-local.properties')
        ) | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
    }
    if ($archivo -and (Test-Path -LiteralPath $archivo)) {
        Get-Content -LiteralPath $archivo -Encoding UTF8 | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object {
            $i = $_.IndexOf('=')
            $props[$_.Substring(0, $i).Trim()] = $_.Substring($i + 1).Trim()
        }
    }
    $url = if ($env:DB_URL) { $env:DB_URL } else { $props['spring.datasource.url'] }
    $usuario = if ($env:DB_USERNAME) { $env:DB_USERNAME } else { $props['spring.datasource.username'] }
    $clave = if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { $props['spring.datasource.password'] }
    if (-not $url) { throw 'No hay datos de conexión: crea application-local.properties o define DB_URL.' }
    if ($url -notmatch '^jdbc:mysql://([^:/]+)(:(\d+))?/([^?]+)') { throw "URL de base de datos no reconocida: $url" }
    [pscustomobject]@{
        Servidor = $Matches[1]
        Puerto   = if ($Matches[3]) { $Matches[3] } else { '3306' }
        Base     = $Matches[4]
        Usuario  = $usuario
        Clave    = $clave
        EsNube   = $Matches[1] -like '*tidbcloud.com'
    }
}

# Busca un programa de MySQL (mysqldump o mysql) en el PATH o en las rutas típicas
function Buscar-ProgramaMySQL([string]$Nombre) {
    if ($Nombre -eq 'mysqldump' -and $Mysqldump) {
        return (Get-Item -LiteralPath $Mysqldump -ErrorAction Stop).FullName
    }
    $enPath = Get-Command "$Nombre.exe" -ErrorAction SilentlyContinue
    if ($enPath) { return $enPath.Source }
    $candidatos = @(
        "C:\Program Files\MySQL\MySQL Server *\bin\$Nombre.exe",
        "C:\Program Files\MySQL\MySQL Workbench *\$Nombre.exe",
        "C:\xampp2\mysql\bin\$Nombre.exe",
        "C:\xampp\mysql\bin\$Nombre.exe"
    )
    foreach ($c in $candidatos) {
        $encontrado = Get-ChildItem $c -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
        if ($encontrado) { return $encontrado.FullName }
    }
    throw "No se encontró $Nombre.exe. Instala MySQL Server o MySQL Workbench, o agrégalo al PATH."
}

if ($Programar -and $Restaurar) {
    throw 'Selecciona programar el respaldo o restaurarlo.'
}
if ($Programar) {
    $powershell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $argumentosTarea = '-NoProfile -ExecutionPolicy Bypass -File "{0}"' -f $PSCommandPath
    if ($Configuracion) {
        $rutaConfiguracion = (Resolve-Path -LiteralPath $Configuracion).Path
        $argumentosTarea += ' -Configuracion "{0}"' -f $rutaConfiguracion
    }
    if ($Mysqldump) {
        $rutaMysqldump = (Get-Item -LiteralPath $Mysqldump).FullName
        $argumentosTarea += ' -Mysqldump "{0}"' -f $rutaMysqldump
    }
    $argumentosTarea += ' -DiasRetencion {0}' -f $DiasRetencion
    $accion = New-ScheduledTaskAction -Execute $powershell -Argument $argumentosTarea -WorkingDirectory $Proyecto
    $horario = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(5) -RepetitionInterval (New-TimeSpan -Minutes 5)
    $ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew
    Register-ScheduledTask -TaskName 'GAJOG BACKUP BD' -Action $accion -Trigger $horario -Settings $ajustes -Force | Out-Null
    Write-Host 'GAJOG BACKUP BD programado cada 5 minutos.'
    return
}

function Restaurar-Base {
    $claveAnterior = $env:MYSQL_PWD
    $codificacionAnterior = $global:OutputEncoding
    $directorioTemporal = $null
    try {
        $ruta = (Resolve-Path -LiteralPath $Restaurar).Path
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

}
if ($Restaurar) {
    Restaurar-Base
    return
}
$carpeta = Join-Path $Proyecto 'Respaldos'
New-Item -ItemType Directory -Force $carpeta | Out-Null
$fecha = (Get-Date -Format 'yyyyMMdd_HHmmss_fff') + '_' + [Guid]::NewGuid().ToString('N').Substring(0, 8)
$sql = Join-Path $carpeta "manual_$fecha.sql"
$inicio = Get-Date
$claveAnterior = $env:MYSQL_PWD

try {
    $bd = Leer-ConexionBD
    $mysqldump = Buscar-ProgramaMySQL 'mysqldump'
    Escribir-Log 'INFO' "RESPALDO iniciado base=$($bd.Base) servidor=$($bd.Servidor)"

    $argumentos = @(
        "--host=$($bd.Servidor)", "--port=$($bd.Puerto)", "--user=$($bd.Usuario)",
        '--opt', '--single-transaction', '--skip-lock-tables', '--no-tablespaces',
        '--default-character-set=utf8mb4', "--result-file=$sql"
    )
    # TiDB Cloud: conexión cifrada y sin estadísticas de columnas (no las soporta)
    if ($bd.EsNube) {
        $argumentos += @('--ssl-mode=REQUIRED', '--column-statistics=0', '--set-gtid-purged=OFF')
    } else {
        $argumentos += @('--events', '--routines', '--triggers')
    }
    $argumentos += $bd.Base

    # La contraseña va por variable de entorno, no aparece en la línea de comandos
    $env:MYSQL_PWD = $bd.Clave
    $ErrorActionPreference = 'Continue'   # los avisos de mysqldump no deben cortar el script
    & $mysqldump @argumentos 2>&1 | Where-Object { $_ -notmatch 'Using a password' } | ForEach-Object { Escribir-Log 'WARN' "mysqldump: $_" }
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($codigo -ne 0 -or -not (Test-Path $sql) -or (Get-Item $sql).Length -eq 0) {
        throw "mysqldump terminó con código $codigo"
    }

    $zip = "$sql.zip"
    Compress-Archive -Path $sql -DestinationPath $zip -Force
    Remove-Item $sql
    $tamanoKb = [math]::Round((Get-Item $zip).Length / 1KB, 1)
    $hash = (Get-FileHash $zip -Algorithm SHA256).Hash.Substring(0, 16)
    $segundos = [math]::Round(((Get-Date) - $inicio).TotalSeconds, 1)
    Escribir-Log 'INFO' "RESPALDO_OK archivo=$(Split-Path $zip -Leaf) tamano=${tamanoKb}KB sha256=$hash duracion=${segundos}s"

    # Retención: borra respaldos antiguos
    $limite = (Get-Date).AddDays(-$DiasRetencion)
    $viejos = Get-ChildItem $carpeta -Filter 'manual_*.sql.zip' | Where-Object { $_.LastWriteTime -lt $limite }
    foreach ($v in $viejos) { Remove-Item $v.FullName; Escribir-Log 'INFO' "RESPALDO retencion: borrado $($v.Name)" }
    exit 0
}
catch {
    if (Test-Path $sql) { Remove-Item $sql }
    Escribir-Log 'ERROR' "RESPALDO_FALLIDO $($_.Exception.Message)"
    exit 1
}
finally {
    if ($null -eq $claveAnterior) {
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    } else {
        $env:MYSQL_PWD = $claveAnterior
    }
}
