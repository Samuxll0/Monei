param(
    [int]$ApiPort = 8080,
    [int]$FrontendPort = 5173
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$envFile = Join-Path $root '.env'

if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith('#')) {
            $eqIndex = $line.IndexOf('=')
            if ($eqIndex -gt 0) {
                $key = $line.Substring(0, $eqIndex).Trim()
                $val = $line.Substring($eqIndex + 1).Trim()
                if (($val.StartsWith('"') -and $val.EndsWith('"')) -or ($val.StartsWith("'") -and $val.EndsWith("'"))) {
                    $val = $val.Substring(1, $val.Length - 2)
                }
                if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($key))) {
                    [Environment]::SetEnvironmentVariable($key, $val, 'Process')
                }
            }
        }
    }
}

if (-not $PSBoundParameters.ContainsKey('ApiPort') -and -not [string]::IsNullOrWhiteSpace($env:MONEI_API_PORT)) {
    $ApiPort = [int]$env:MONEI_API_PORT
}
if (-not $PSBoundParameters.ContainsKey('FrontendPort') -and -not [string]::IsNullOrWhiteSpace($env:MONEI_FRONTEND_PORT)) {
    $FrontendPort = [int]$env:MONEI_FRONTEND_PORT
}

foreach ($varName in @('DB_USER', 'DB_PASSWORD', 'DB_ROOT_PASSWORD')) {
    $value = [Environment]::GetEnvironmentVariable($varName)
    if ([string]::IsNullOrWhiteSpace($value)) {
        throw "Falta la variable de entorno requerida: $varName. Copia .env.example a .env o configúrala antes de ejecutar dev.ps1."
    }
}

if ([string]::IsNullOrWhiteSpace($env:DB_NAME)) { $env:DB_NAME = 'monei' }
if ([string]::IsNullOrWhiteSpace($env:DB_PORT)) { $env:DB_PORT = '3306' }
if ([string]::IsNullOrWhiteSpace($env:DB_URL)) {
    $env:DB_URL = "jdbc:mysql://localhost:$($env:DB_PORT)/$($env:DB_NAME)?serverTimezone=UTC&characterEncoding=utf8"
}

$env:MONEI_API_PORT = "$ApiPort"
$env:MONEI_FRONTEND_PORT = "$FrontendPort"

Write-Host "Levantando MySQL 8 y MailHog con Docker Compose..."
docker compose -f (Join-Path $root 'docker-compose.yml') up -d --wait db
docker compose -f (Join-Path $root 'docker-compose.yml') up -d mailhog

Write-Host "Iniciando Monei en local..."
Write-Host "  Frontend: http://localhost:$FrontendPort"
Write-Host "  API /health: http://localhost:$ApiPort/health"
Write-Host "  MailHog UI: http://localhost:$(if ($env:MAILHOG_UI_PORT) { $env:MAILHOG_UI_PORT } else { '8025' })"

$backendProc = Start-Process -FilePath (Join-Path $root 'backend\mvnw.cmd') `
    -ArgumentList 'spring-boot:run', '-Dspring-boot.run.profiles=dev' `
    -WorkingDirectory (Join-Path $root 'backend') `
    -PassThru -NoNewWindow

$frontendProc = Start-Process -FilePath 'cmd.exe' `
    -ArgumentList '/c', 'npm', 'run', 'dev' `
    -WorkingDirectory (Join-Path $root 'frontend') `
    -PassThru -NoNewWindow

try {
    Wait-Process -Id $backendProc.Id, $frontendProc.Id
}
finally {
    foreach ($proc in @($backendProc, $frontendProc)) {
        if ($proc -and -not $proc.HasExited) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        }
    }
}
