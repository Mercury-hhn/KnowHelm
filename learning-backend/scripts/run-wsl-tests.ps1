param(
    [string[]]$Tests = @(),
    [switch]$ResetDb
)

function Convert-ToWslPath {
    param([string]$WindowsPath)

    $resolved = (Resolve-Path -LiteralPath $WindowsPath).Path
    $drive = $resolved.Substring(0, 1).ToLowerInvariant()
    $rest = $resolved.Substring(2).Replace('\', '/')
    return "/mnt/$drive$rest"
}

$scriptPath = Join-Path $PSScriptRoot "prepare-wsl-test-stack.sh"
$wslScriptPath = Convert-ToWslPath $scriptPath
$args = @()
if ($ResetDb) {
    $args += "--reset-db"
}

$command = "'$wslScriptPath'"
if ($args.Count -gt 0) {
    $command += " " + ($args -join " ")
}

$envLines = wsl bash -lc $command
if ($LASTEXITCODE -ne 0) {
    throw "Failed to prepare WSL test stack."
}

foreach ($line in $envLines) {
    if ($line -match '^(TEST_[A-Z0-9_]+)=(.*)$') {
        [System.Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
    }
}

if ($Tests.Count -gt 0) {
    $joined = $Tests -join ","
    mvn -q "-Dtest=$joined" clean test
    exit $LASTEXITCODE
}

mvn -q clean test
exit $LASTEXITCODE
