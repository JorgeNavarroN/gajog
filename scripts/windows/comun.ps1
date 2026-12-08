# =====================================================================
# GAJOG TKD - Funciones comunes de los scripts de mantenimiento
# (se carga con:  . "$PSScriptRoot\comun.ps1")
# =====================================================================
$ErrorActionPreference = 'Stop'
$Proyecto = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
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
    $archivo = Join-Path $Proyecto 'src\main\resources\application-local.properties'
    if (Test-Path $archivo) {
        Get-Content $archivo -Encoding UTF8 | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object {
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
