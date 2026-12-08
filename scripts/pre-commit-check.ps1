# Pre-commit Security & Quality Check Script (PowerShell)
# Run before pushing to ensure no secrets or unwanted files

$ErrorActionPreference = "Continue"
$ERRORS = 0
$WARNINGS = 0

function Write-ErrorMsg {
    param([string]$Message)
    Write-Host "✗ ERROR: $Message" -ForegroundColor Red
    $script:ERRORS++
}

function Write-WarnMsg {
    param([string]$Message)
    Write-Host "⚠ WARNING: $Message" -ForegroundColor Yellow
    $script:WARNINGS++
}

function Write-SuccessMsg {
    param([string]$Message)
    Write-Host "✓ $Message" -ForegroundColor Green
}

Write-Host "=========================================="
Write-Host "Pre-Commit Security & Quality Checks"
Write-Host "=========================================="
Write-Host ""

# ============================================================================
# 1. CHECK FOR SECRETS & CREDENTIALS
# ============================================================================
Write-Host "🔒 Checking for secrets and credentials..."

$stagedFiles = git diff --cached --name-only
if ($stagedFiles) {
    $secretPatterns = @(
        'password',
        'secret',
        'apikey',
        'api_key',
        'token',
        'bearer',
        'jwt',
        'private_key',
        'access_key'
    )
    
    foreach ($file in $stagedFiles) {
        if (Test-Path $file) {
            $content = Get-Content $file -Raw -ErrorAction SilentlyContinue
            foreach ($pattern in $secretPatterns) {
                if ($content -match $pattern) {
                    Write-WarnMsg "Potential secret pattern '$pattern' found in: $file"
                }
            }
        }
    }
    
    # Check for credential files
    $credFiles = $stagedFiles | Where-Object { $_ -match '\.(env|credentials|key|pem)$' }
    if ($credFiles) {
        Write-ErrorMsg "Credential files detected:"
        $credFiles | ForEach-Object { Write-Host "  $_" }
    }
    
    # Check for application configs
    $configFiles = $stagedFiles | Where-Object { $_ -match 'application\.(properties|yml)$' }
    if ($configFiles) {
        Write-WarnMsg "Application config files detected. Ensure no real credentials:"
        $configFiles | ForEach-Object { Write-Host "  $_" }
    }
}

Write-SuccessMsg "Secret check complete"
Write-Host ""

# ============================================================================
# 2. CHECK FOR PERSONAL CONFIGURATION FILES
# ============================================================================
Write-Host "🔧 Checking for personal configuration files..."

$personalPatterns = @(
    '.idea\workspace.xml',
    '.vscode\settings.json',
    '.cursorrules',
    '.windsurfrules',
    'mcp.json',
    '.mcp.json',
    '.agents\',
    '.cursor\',
    '.claude\',
    '.windsurf\',
    'docker-compose.override.yml'
)

foreach ($pattern in $personalPatterns) {
    $matches = $stagedFiles | Where-Object { $_ -like "*$pattern*" }
    if ($matches) {
        Write-WarnMsg "Personal config detected: $pattern"
    }
}

Write-SuccessMsg "Personal config check complete"
Write-Host ""

# ============================================================================
# 3. CHECK FOR BUILD ARTIFACTS
# ============================================================================
Write-Host "📦 Checking for build artifacts..."

$buildPatterns = @(
    '*\target\*',
    '*\build\*',
    '*\node_modules\*',
    '*.class',
    '*.jar',
    '*.war'
)

foreach ($pattern in $buildPatterns) {
    $matches = $stagedFiles | Where-Object { $_ -like $pattern }
    if ($matches) {
        Write-ErrorMsg "Build artifacts detected matching: $pattern"
        $matches | ForEach-Object { Write-Host "  $_" }
    }
}

Write-SuccessMsg "Build artifact check complete"
Write-Host ""

# ============================================================================
# 4. CHECK FOR LARGE FILES
# ============================================================================
Write-Host "📏 Checking for large files (>5MB)..."

foreach ($file in $stagedFiles) {
    if (Test-Path $file) {
        $size = (Get-Item $file).Length
        if ($size -gt 5242880) {  # 5MB
            $sizeMB = [math]::Round($size / 1MB, 2)
            Write-WarnMsg "Large file detected: $file ($sizeMB MB)"
        }
    }
}

Write-SuccessMsg "Large file check complete"
Write-Host ""

# ============================================================================
# 5. CHECK FOR PROPER LINE ENDINGS
# ============================================================================
Write-Host "📝 Checking for proper line endings..."

$lfPatterns = @('*.java', '*.xml', '*.yml', '*.yaml', '*.sql', '*.sh', '*.proto')

foreach ($pattern in $lfPatterns) {
    $matches = $stagedFiles | Where-Object { $_ -like $pattern }
    foreach ($file in $matches) {
        if (Test-Path $file) {
            $content = Get-Content $file -Raw
            if ($content -match "`r`n") {
                Write-WarnMsg "File has CRLF line endings (should be LF): $file"
            }
        }
    }
}

Write-SuccessMsg "Line ending check complete"
Write-Host ""

# ============================================================================
# 6. CHECK FOR DEBUG CODE
# ============================================================================
Write-Host "🐛 Checking for debug code..."

$debugPatterns = @(
    'console\.log',
    'System\.out\.println',
    'printStackTrace',
    'TODO:',
    'FIXME:',
    'XXX:',
    'HACK:'
)

$diff = git diff --cached
foreach ($pattern in $debugPatterns) {
    if ($diff -match $pattern) {
        Write-WarnMsg "Debug code pattern detected: $pattern"
    }
}

Write-SuccessMsg "Debug code check complete"
Write-Host ""

# ============================================================================
# 7. CHECK GIT CONFIG
# ============================================================================
Write-Host "⚙️  Checking Git configuration..."

try {
    $userName = git config user.name 2>$null
    if (-not $userName) {
        Write-ErrorMsg "Git user.name not configured!"
        Write-Host "  Run: git config user.name 'Your Name'"
    }
} catch {}

try {
    $userEmail = git config user.email 2>$null
    if (-not $userEmail) {
        Write-ErrorMsg "Git user.email not configured!"
        Write-Host "  Run: git config user.email 'your.email@example.com'"
    }
} catch {}

Write-SuccessMsg "Git config check complete"
Write-Host ""

# ============================================================================
# SUMMARY
# ============================================================================
Write-Host "=========================================="
Write-Host "Pre-Commit Check Summary"
Write-Host "=========================================="
Write-Host "Errors:   $ERRORS" -ForegroundColor $(if ($ERRORS -gt 0) { "Red" } else { "Green" })
Write-Host "Warnings: $WARNINGS" -ForegroundColor $(if ($WARNINGS -gt 0) { "Yellow" } else { "Green" })
Write-Host ""

if ($ERRORS -gt 0) {
    Write-Host "❌ Pre-commit check FAILED" -ForegroundColor Red
    Write-Host "Please fix the errors above before committing."
    exit 1
}
elseif ($WARNINGS -gt 0) {
    Write-Host "⚠️  Pre-commit check passed with warnings" -ForegroundColor Yellow
    Write-Host "Review the warnings above before proceeding."
    Write-Host ""
    $response = Read-Host "Continue with commit? (y/N)"
    if ($response -ne 'y' -and $response -ne 'Y') {
        exit 1
    }
}
else {
    Write-Host "✅ Pre-commit check PASSED" -ForegroundColor Green
    Write-Host "All checks passed! Safe to commit."
}

exit 0
