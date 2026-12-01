param(
    [int]$ApiPort = 8080,
    [int]$FrontendPort = 5173
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$env:MONEI_API_PORT = "$ApiPort"
$env:MONEI_FRONTEND_PORT = "$FrontendPort"

Write-Host "Iniciando Monei en local..."
Write-Host "  Frontend: http://localhost:$FrontendPort"
Write-Host "  API /health: http://localhost:$ApiPort/health"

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
