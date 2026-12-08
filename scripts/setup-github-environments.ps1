<#
.SYNOPSIS
Creates both 'staging' and 'production' GitHub Environments using the GitHub CLI (gh),
keeping staging as the active deployment area (ENABLE_PRODUCTION_DEPLOY=false).

.EXAMPLE
.\scripts\setup-github-environments.ps1 -Repo "yourorg/NexusObserver"
.\scripts\setup-github-environments.ps1 -Repo "yourorg/NexusObserver" -Reviewer "octocat"
#>
param(
    [string]$Repo = "",
    [string]$Reviewer = ""
)

$ErrorActionPreference = "Stop"

if (-not $Repo) {
    $Repo = (gh repo view --json nameWithOwner -q .nameWithOwner 2>$null)
}
if (-not $Repo) {
    Write-Error "Provide -Repo '<owner/repo>' or run inside a cloned GitHub repository."
}

Write-Host "Creating GitHub environments for $Repo..."

# 1. Create 'staging' environment
$stagingBody = "{}"
$stagingBody | gh api -X PUT "repos/$Repo/environments/staging" `
    -H "Accept: application/vnd.github+json" --input - | Out-Null
Write-Host "Created/updated 'staging' environment."

# 2. Create 'production' environment
$prodPayload = @{}
if ($Reviewer) {
    $userId = [int](gh api "users/$Reviewer" -q .id)
    $prodPayload["reviewers"] = @(
        @{
            type = "User"
            id = $userId
        }
    )
    $prodPayload["deployment_branch_policy"] = @{
        protected_branches = $false
        custom_branch_policies = $true
    }
}

$prodJson = if ($prodPayload.Count -gt 0) { $prodPayload | ConvertTo-Json -Depth 5 } else { "{}" }
$prodJson | gh api -X PUT "repos/$Repo/environments/production" `
    -H "Accept: application/vnd.github+json" --input - | Out-Null
Write-Host "Created/updated 'production' environment."

if ($Reviewer) {
    try {
        gh api -X POST "repos/$Repo/environments/production/deployment-branch-policies" `
            -H "Accept: application/vnd.github+json" -f name="v*" -f type="tag" | Out-Null
    } catch {
        # Branch policy requires GitHub Pro/Team on private repos
    }
}

# 3. Keep staging active by default
gh variable set ENABLE_PRODUCTION_DEPLOY --repo $Repo --body "false"
Write-Host "Set ENABLE_PRODUCTION_DEPLOY=false (staging active)."

Write-Host ""
Write-Host "Next: set your base64 kubeconfig secrets:"
Write-Host "  gh secret set KUBECONFIG_STAGING --repo $Repo --env staging"
Write-Host "  gh secret set KUBECONFIG_PRODUCTION --repo $Repo --env production"
