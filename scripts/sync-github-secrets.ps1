<#
.SYNOPSIS
Reads secret values from .env and uploads non-empty CI/CD secrets to GitHub Environments.

.EXAMPLE
.\scripts\sync-github-secrets.ps1 -Env staging
.\scripts\sync-github-secrets.ps1 -Env all
#>
param(
    [ValidateSet("staging", "production", "all")]
    [string]$Env = "staging",
    [string]$EnvFile = ".env"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $EnvFile)) {
    Write-Error "Env file '$EnvFile' not found. Copy .env.example to .env and populate secrets first."
}

$vars = @{}
foreach ($rawLine in Get-Content $EnvFile) {
    $line = $rawLine.Trim()
    if (-not $line -or $line.StartsWith("#")) { continue }
    $idx = $line.IndexOf("=")
    if ($idx -lt 1) { continue }
    $key = $line.Substring(0, $idx).Trim()
    $val = $line.Substring($idx + 1).Trim().Trim('"').Trim("'")
    $vars[$key] = $val
}

$repo = $vars["GITHUB_REPO"]
if (-not $repo) {
    $repo = (gh repo view --json nameWithOwner -q .nameWithOwner 2>$null)
}
if (-not $repo) {
    Write-Error "GITHUB_REPO is not set in $EnvFile and could not be detected via gh."
}

function Set-EnvSecretIfPresent {
    param([string]$SecretName, [string]$EnvironmentName, [string]$Value)
    if ([string]::IsNullOrWhiteSpace($Value)) {
        Write-Host "Skipped $SecretName ($EnvironmentName): empty in $EnvFile" -ForegroundColor Yellow
        return
    }
    $Value | gh secret set $SecretName --repo $repo --env $EnvironmentName
    Write-Host "[OK] Uploaded $SecretName to '$EnvironmentName' environment." -ForegroundColor Green
}

$targets = if ($Env -eq "all") { @("staging", "production") } else { @($Env) }

foreach ($target in $targets) {
    if ($target -eq "staging") {
        Set-EnvSecretIfPresent -SecretName "KUBECONFIG_STAGING" -EnvironmentName "staging" -Value $vars["KUBECONFIG_STAGING"]
    }
    if ($target -eq "production") {
        Set-EnvSecretIfPresent -SecretName "KUBECONFIG_PRODUCTION" -EnvironmentName "production" -Value $vars["KUBECONFIG_PRODUCTION"]
    }
    Set-EnvSecretIfPresent -SecretName "SLACK_WEBHOOK_URL" -EnvironmentName $target -Value $vars["SLACK_WEBHOOK_URL"]
}

if ($vars["ENABLE_PRODUCTION_DEPLOY"]) {
    gh variable set ENABLE_PRODUCTION_DEPLOY --repo $repo --body $vars["ENABLE_PRODUCTION_DEPLOY"]
    Write-Host "[OK] Set ENABLE_PRODUCTION_DEPLOY=$($vars['ENABLE_PRODUCTION_DEPLOY']) on $repo." -ForegroundColor Green
}
