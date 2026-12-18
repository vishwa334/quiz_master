# Loads .env (gitignored) into this process and starts the backend. Usage: .\run-backend.ps1
$envFile = Join-Path $PSScriptRoot ".env"
if (-not (Test-Path $envFile)) { Write-Error "Create .env from .env.example first"; exit 1 }
Get-Content $envFile | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    Set-Item -Path "Env:$($name.Trim())" -Value $value.Trim()
}
Set-Location $PSScriptRoot
& .\mvnw.cmd spring-boot:run
