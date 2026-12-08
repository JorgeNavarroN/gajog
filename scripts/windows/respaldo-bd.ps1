<#
.SYNOPSIS
  GAJOG TKD - Respaldo de la base de datos con mysqldump.
.DESCRIPTION
  Genera backups\manual_AAAAMMDD_HHMMSS.sql.zip con la estructura y los datos,
  borra los respaldos con más de -DiasRetencion días y deja el resultado en
  logs\mantenimiento.log. Lo ejecuta el Programador de tareas de Windows
  (ver programar-tareas.ps1) o se puede correr a mano.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\windows\respaldo-bd.ps1
#>
param(
    [int]$DiasRetencion = 7
)
. "$PSScriptRoot\comun.ps1"

$carpeta = Join-Path $Proyecto 'backups'
New-Item -ItemType Directory -Force $carpeta | Out-Null
$fecha = Get-Date -Format 'yyyyMMdd_HHmmss'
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
