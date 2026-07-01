$ErrorActionPreference = "Stop"

Set-Location $PSScriptRoot

$port = if ($args.Count -gt 0) { $args[0] } else { "8080" }
$maven = Get-Command mvn -ErrorAction SilentlyContinue
$java = Get-Command java -ErrorAction SilentlyContinue
$jar = Join-Path $PSScriptRoot "target\crawler-search-engine.jar"

Write-Host "Starting crawler search API on http://localhost:$port"
Write-Host "Run the React frontend from ..\frontend with npm run dev."

if ($maven) {
    mvn exec:java "-Dexec.args=$port"
    exit $LASTEXITCODE
}

if ($java -and (Test-Path $jar)) {
    java -jar $jar $port
    exit $LASTEXITCODE
}

Write-Host ""
Write-Host "Java and Maven are required to run from source."
Write-Host "Install Java 8+ and Maven, then run:"
Write-Host "  cd `"$PSScriptRoot`""
Write-Host "  mvn exec:java"
Write-Host ""
Write-Host "If you already built the app, run:"
Write-Host "  java -jar target\crawler-search-engine.jar $port"
exit 1
