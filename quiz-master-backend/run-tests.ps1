# Unit tests:            .\run-tests.ps1
# Unit + integration:    .\run-tests.ps1 -Integration   (uses .env; DB schema "it_test" in the local PostgreSQL)
param([switch]$Integration)
Set-Location $PSScriptRoot
if ($Integration) {
    Get-Content .env | Where-Object { $_ -match '^\s*[A-Z_]+=' } | ForEach-Object {
        $name, $value = $_ -split '=', 2; Set-Item -Path "Env:$($name.Trim())" -Value $value.Trim()
    }
    & .\mvnw.cmd test
} else {
    & .\mvnw.cmd test "-DexcludedGroups=integration"
}
