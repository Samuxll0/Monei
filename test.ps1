$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

Write-Host "Ejecutando pruebas del backend (unitarias e integración)..."
& (Join-Path $root 'backend\mvnw.cmd') -f (Join-Path $root 'backend\pom.xml') verify
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Host "Ejecutando pruebas del frontend (Vitest)..."
npm --prefix (Join-Path $root 'frontend') test
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Host "Todas las pruebas finalizaron correctamente."
