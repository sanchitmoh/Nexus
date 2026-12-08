# Setup Git Hooks for NexusObserver (PowerShell)
# Installs pre-commit checks automatically

$ErrorActionPreference = "Stop"

$SCRIPT_DIR = Split-Path -Parent $MyInvocation.MyCommand.Path
$REPO_ROOT = Split-Path -Parent $SCRIPT_DIR
$GIT_HOOKS_DIR = Join-Path $REPO_ROOT ".git\hooks"

Write-Host "=========================================="
Write-Host "Git Hooks Setup"
Write-Host "=========================================="
Write-Host ""

# Check if we're in a git repository
if (-not (Test-Path (Join-Path $REPO_ROOT ".git"))) {
    Write-Host "Warning: Not in a Git repository" -ForegroundColor Yellow
    exit 1
}

# Create hooks directory if it doesn't exist
if (-not (Test-Path $GIT_HOOKS_DIR)) {
    New-Item -ItemType Directory -Path $GIT_HOOKS_DIR -Force | Out-Null
}

# Create pre-commit hook
Write-Host "Installing pre-commit hook..." -ForegroundColor Green

$preCommitContent = @'
#!/bin/bash
# Auto-generated pre-commit hook
# Runs security and quality checks before commit

SCRIPT_DIR="$(git rev-parse --show-toplevel)/scripts"

# Try PowerShell script first (Windows)
if [ -f "${SCRIPT_DIR}/pre-commit-check.ps1" ] && command -v pwsh &> /dev/null; then
    pwsh -File "${SCRIPT_DIR}/pre-commit-check.ps1"
    exit $?
elif [ -f "${SCRIPT_DIR}/pre-commit-check.sh" ]; then
    exec "${SCRIPT_DIR}/pre-commit-check.sh"
else
    echo "Warning: pre-commit check scripts not found"
    exit 0
fi
'@

$preCommitPath = Join-Path $GIT_HOOKS_DIR "pre-commit"
Set-Content -Path $preCommitPath -Value $preCommitContent -NoNewline
Write-Host "[OK] Pre-commit hook installed" -ForegroundColor Green

# Create pre-push hook
Write-Host "Installing pre-push hook..." -ForegroundColor Green

$prePushContent = @'
#!/bin/bash
# Auto-generated pre-push hook
# Additional checks before pushing

echo "Running pre-push checks..."

# Check if pushing to main/master
current_branch=$(git rev-parse --abbrev-ref HEAD)
if [ "$current_branch" = "main" ] || [ "$current_branch" = "master" ]; then
    echo "Warning: Pushing directly to $current_branch"
    read -p "Are you sure? (y/N): " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        echo "Push cancelled"
        exit 1
    fi
fi

echo "Pre-push checks passed"
exit 0
'@

$prePushPath = Join-Path $GIT_HOOKS_DIR "pre-push"
Set-Content -Path $prePushPath -Value $prePushContent -NoNewline
Write-Host "[OK] Pre-push hook installed" -ForegroundColor Green

Write-Host ""
Write-Host "=========================================="
Write-Host "Git Hooks Installation Complete"
Write-Host "=========================================="
Write-Host ""
Write-Host "Installed hooks:"
Write-Host "  • pre-commit  - Security & quality checks"
Write-Host "  • pre-push    - Branch protection"
Write-Host ""
Write-Host "To skip hooks (use sparingly):"
Write-Host "  git commit --no-verify"
Write-Host "  git push --no-verify"
Write-Host ""

exit 0
