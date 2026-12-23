param(
    [string]$EnvPath = (Join-Path $PSScriptRoot "..\.env"),
    [string]$TestDb = "learning_test",
    [int]$RedisPort = 6380,
    [switch]$ResetDb
)

function Read-EnvMap {
    param([string]$Path)

    if (-not (Test-Path $Path)) {
        throw "Env file not found: $Path"
    }

    $map = @{}
    Get-Content $Path | ForEach-Object {
        if ($_ -match '^(?!#)([^=]+)=(.*)$') {
            $map[$matches[1]] = $matches[2]
        }
    }
    return $map
}

function Invoke-WslCommand {
    param(
        [Parameter(Mandatory)]
        [string]$Command,
        [hashtable]$Env = @{}
    )

    $args = @("-e")
    foreach ($entry in $Env.GetEnumerator()) {
        $args += "env"
        break
    }
    foreach ($entry in $Env.GetEnumerator()) {
        $args += "$($entry.Key)=$($entry.Value)"
    }
    $args += @("bash", "-lc", $Command)
    & wsl @args
    if ($LASTEXITCODE -ne 0) {
        throw "WSL command failed: $Command"
    }
}

$envMap = Read-EnvMap -Path $EnvPath
$dbPassword = $envMap["DB_PASSWORD"]
if (-not $dbPassword) {
    throw "DB_PASSWORD is required in $EnvPath"
}

$schemaPath = (Resolve-Path (Join-Path $PSScriptRoot "..\src\main\resources\db\schema-complete.sql")).Path
$wslSchemaPath = "/mnt/" + $schemaPath.Substring(0, 1).ToLower() + $schemaPath.Substring(2).Replace("\", "/")

if ($ResetDb) {
    Write-Host "Dropping existing test database '$TestDb'..."
    Invoke-WslCommand -Env @{ PGPASSWORD = $dbPassword } -Command @"
psql -h localhost -U postgres -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$TestDb' AND pid <> pg_backend_pid();"
psql -h localhost -U postgres -d postgres -c "DROP DATABASE IF EXISTS $TestDb;"
"@
}

Write-Host "Ensuring PostgreSQL test database '$TestDb' exists..."
Invoke-WslCommand -Env @{ PGPASSWORD = $dbPassword } -Command "if ! psql -h localhost -U postgres -d postgres -At -c ""SELECT 1 FROM pg_database WHERE datname = '$TestDb'"" | grep -q 1; then psql -h localhost -U postgres -d postgres -c ""CREATE DATABASE $TestDb;""; fi"
Invoke-WslCommand -Env @{ PGPASSWORD = $dbPassword } -Command "psql -h localhost -U postgres -d $TestDb -c ""CREATE EXTENSION IF NOT EXISTS vector;"""
Invoke-WslCommand -Env @{ PGPASSWORD = $dbPassword } -Command "psql -h localhost -U postgres -d $TestDb -f ""$wslSchemaPath"""

Write-Host "Starting isolated Redis for tests on port $RedisPort..."
Invoke-WslCommand -Command "if ! redis-cli -p $RedisPort ping >/dev/null 2>&1; then redis-server --port $RedisPort --save """" --appendonly no --daemonize yes; fi"
Invoke-WslCommand -Command "redis-cli -p $RedisPort ping"

Write-Host ""
Write-Host "WSL test environment is ready."
Write-Host "Suggested PowerShell session variables:"
Write-Host "  `$env:TEST_DB_URL='jdbc:postgresql://localhost:5432/$TestDb?currentSchema=public'"
Write-Host "  `$env:TEST_DB_USERNAME='postgres'"
Write-Host "  `$env:TEST_DB_PASSWORD='<use value from learning-backend/.env>'"
Write-Host "  `$env:TEST_REDIS_HOST='localhost'"
Write-Host "  `$env:TEST_REDIS_PORT='$RedisPort'"
Write-Host "  `$env:TEST_REDIS_PASSWORD=''"
