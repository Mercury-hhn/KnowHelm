param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Args
)

function Convert-ToWslPath {
    param([string]$WindowsPath)

    $resolved = (Resolve-Path -LiteralPath $WindowsPath).Path
    $drive = $resolved.Substring(0, 1).ToLowerInvariant()
    $rest = $resolved.Substring(2).Replace('\', '/')
    return "/mnt/$drive$rest"
}

$scriptPath = Join-Path $PSScriptRoot "run-wsl-backend.sh"
$wslScriptPath = Convert-ToWslPath $scriptPath
$joinedArgs = ($Args | ForEach-Object { "'$_'" }) -join " "
$command = "'$wslScriptPath'"
if ($joinedArgs) {
    $command += " " + $joinedArgs
}

wsl bash -lc $command
exit $LASTEXITCODE
