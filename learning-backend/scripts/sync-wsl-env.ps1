param(
    [string]$EnvPath = (Join-Path $PSScriptRoot "..\\.env"),
    [string]$Database = "learning",
    [string]$DbPort = "5432",
    [string]$RedisPort = "6379",
    [switch]$UseWslIp,
    [switch]$EnableRealAi
)

function Get-WslHost {
    if (-not $UseWslIp) {
        return "localhost"
    }

    $wslIp = (wsl hostname -I).Trim().Split(' ', [System.StringSplitOptions]::RemoveEmptyEntries)[0]
    if (-not $wslIp) {
        throw "Unable to resolve current WSL IP."
    }
    return $wslIp
}

function Get-WslEnvVar {
    param([string]$Name)

    $value = (wsl bash -lic "printenv $Name") 2>$null
    if ([string]::IsNullOrWhiteSpace($value)) {
        return $null
    }
    return $value.Trim()
}

function Set-OrAppendLine {
    param(
        [System.Collections.Generic.List[string]]$Lines,
        [string]$Key,
        [string]$Value
    )

    $prefix = "$Key="
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        if ($Lines[$i].StartsWith($prefix)) {
            $Lines[$i] = "$Key=$Value"
            return
        }
    }
    $Lines.Add("$Key=$Value") | Out-Null
}

function Test-HasText {
    param([string]$Value)

    return -not [string]::IsNullOrWhiteSpace($Value)
}

function Test-ConfiguredSecret {
    param([string]$Value)

    if ([string]::IsNullOrWhiteSpace($Value)) {
        return $false
    }

    $normalized = $Value.Trim().ToLowerInvariant()
    if ($normalized.Contains("placeholder")) {
        return $false
    }

    if ($normalized -in @("changeme", "change-me", "change_me", "example", "example-key", "test-key", "demo-key")) {
        return $false
    }

    return -not (
        $normalized.StartsWith("your_") -or
        $normalized.StartsWith("test-") -or
        $normalized.StartsWith("demo-") -or
        $normalized.StartsWith("sk-test")
    )
}

$resolvedEnvPath = (Resolve-Path -LiteralPath (Split-Path -Parent $EnvPath) -ErrorAction Stop).Path
$resolvedEnvPath = Join-Path $resolvedEnvPath (Split-Path -Leaf $EnvPath)
$templatePath = Join-Path (Split-Path $PSScriptRoot -Parent) "..\\.env.example"
$templatePath = [System.IO.Path]::GetFullPath($templatePath)

if (-not (Test-Path $resolvedEnvPath)) {
    if (-not (Test-Path $templatePath)) {
        throw "Env file not found: $resolvedEnvPath, and template missing: $templatePath"
    }
    Copy-Item -Path $templatePath -Destination $resolvedEnvPath
}

$hostName = Get-WslHost
$lines = [System.Collections.Generic.List[string]]::new()
$lines.AddRange([string[]](Get-Content -Path $resolvedEnvPath))

Set-OrAppendLine -Lines $lines -Key "DB_URL" -Value ("jdbc:postgresql://{0}:{1}/{2}?currentSchema=public" -f $hostName, $DbPort, $Database)
Set-OrAppendLine -Lines $lines -Key "REDIS_HOST" -Value $hostName
Set-OrAppendLine -Lines $lines -Key "REDIS_PORT" -Value $RedisPort

$redisPassword = Get-WslEnvVar "REDIS_PASSWORD"
if ($redisPassword) {
    Set-OrAppendLine -Lines $lines -Key "REDIS_PASSWORD" -Value $redisPassword
}

$aiEnvMap = @(
    @{ Key = "AI_BASE_URL"; Sources = @("AI_BASE_URL", "OPENAI_BASE_URL") },
    @{ Key = "AI_API_KEY"; Sources = @("AI_API_KEY", "OPENAI_API_KEY") },
    @{ Key = "AI_MODEL"; Sources = @("AI_MODEL", "OPENAI_MODEL") },
    @{ Key = "EMBEDDING_BASE_URL"; Sources = @("EMBEDDING_BASE_URL", "OPENAI_EMBEDDING_BASE_URL") },
    @{ Key = "EMBEDDING_API_KEY"; Sources = @("EMBEDDING_API_KEY", "OPENAI_EMBEDDING_API_KEY", "OPENAI_API_KEY") },
    @{ Key = "EMBEDDING_MODEL"; Sources = @("EMBEDDING_MODEL", "OPENAI_EMBEDDING_MODEL") }
)

$importedKeys = [System.Collections.Generic.List[string]]::new()
foreach ($mapping in $aiEnvMap) {
    $resolvedValue = $null
    foreach ($source in $mapping.Sources) {
        $candidate = Get-WslEnvVar $source
        if ($candidate) {
            $resolvedValue = $candidate
            break
        }
    }
    if ($resolvedValue) {
        Set-OrAppendLine -Lines $lines -Key $mapping.Key -Value $resolvedValue
        $importedKeys.Add($mapping.Key) | Out-Null
    }
}

if ($EnableRealAi) {
    Set-OrAppendLine -Lines $lines -Key "AI_MOCK_ENABLED" -Value "false"
    Set-OrAppendLine -Lines $lines -Key "RAG_ENABLED" -Value "true"
}

$lineMap = @{}
foreach ($line in $lines) {
    if ($line -match '^(?!#)([^=]+)=(.*)$') {
        $lineMap[$matches[1]] = $matches[2]
    }
}

$effectiveAiMock = $lineMap["AI_MOCK_ENABLED"]
$effectiveRagEnabled = $lineMap["RAG_ENABLED"]
$aiEnabled = (-not [System.Convert]::ToBoolean(($effectiveAiMock ?? "false"))) -and (Test-ConfiguredSecret $lineMap["AI_API_KEY"])

$embeddingEnabled = $false
if ([System.Convert]::ToBoolean(($effectiveRagEnabled ?? "true"))) {
    if (Test-ConfiguredSecret $lineMap["EMBEDDING_API_KEY"]) {
        $embeddingEnabled = $true
    } elseif ((Test-ConfiguredSecret $lineMap["AI_API_KEY"]) -and $lineMap["AI_BASE_URL"] -eq $lineMap["EMBEDDING_BASE_URL"]) {
        $embeddingEnabled = $true
    }
}

Set-OrAppendLine -Lines $lines -Key "SPRING_AI_OPENAI_CHAT_ENABLED" -Value ($aiEnabled.ToString().ToLowerInvariant())
# 兼容旧脚本/旧说明，保留 legacy alias，真实开关以 SPRING_AI_OPENAI_CHAT_ENABLED 为准。
Set-OrAppendLine -Lines $lines -Key "SPRING_AI_OPENAI_ENABLED" -Value ($aiEnabled.ToString().ToLowerInvariant())
Set-OrAppendLine -Lines $lines -Key "SPRING_AI_OPENAI_EMBEDDING_ENABLED" -Value ($embeddingEnabled.ToString().ToLowerInvariant())

Set-Content -Path $resolvedEnvPath -Value $lines

Write-Host "Updated runtime env at $resolvedEnvPath"
Write-Host "DB host=$hostName dbPort=$DbPort redisPort=$RedisPort database=$Database"
if ($EnableRealAi) {
    Write-Host "Real AI mode enabled in .env (AI_MOCK_ENABLED=false, RAG_ENABLED=true)"
}
Write-Host "Computed Spring AI flags: chat=$($aiEnabled.ToString().ToLowerInvariant()) embedding=$($embeddingEnabled.ToString().ToLowerInvariant())"
Write-Host "Primary runtime toggles: SPRING_AI_OPENAI_CHAT_ENABLED / SPRING_AI_OPENAI_EMBEDDING_ENABLED"
if ($importedKeys.Count -gt 0) {
    Write-Host ("Imported WSL AI keys: " + ($importedKeys -join ", "))
} else {
    Write-Host "No AI/Embedding env vars detected in WSL shell; existing .env values were kept."
}
