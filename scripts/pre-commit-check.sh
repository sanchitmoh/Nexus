#!/bin/bash
# Pre-commit Security & Quality Check Script
# Run before pushing to ensure no secrets or unwanted files

set -e

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

ERRORS=0
WARNINGS=0

log_error() {
    echo -e "${RED}✗ ERROR:${NC} $1"
    ERRORS=$((ERRORS + 1))
}

log_warn() {
    echo -e "${YELLOW}⚠ WARNING:${NC} $1"
    WARNINGS=$((WARNINGS + 1))
}

log_success() {
    echo -e "${GREEN}✓${NC} $1"
}

echo "=========================================="
echo "Pre-Commit Security & Quality Checks"
echo "=========================================="
echo ""

# ============================================================================
# 1. CHECK FOR SECRETS & CREDENTIALS
# ============================================================================
echo "🔒 Checking for secrets and credentials..."

# Check for common secret patterns
if git diff --cached --name-only | xargs grep -E -i '(password|secret|apikey|api_key|token|bearer|jwt|private_key|access_key)' 2>/dev/null; then
    log_error "Potential secrets found in staged files!"
    echo "  Review the matches above and ensure they are not real credentials."
fi

# Check for environment files
if git diff --cached --name-only | grep -E '\.(env|credentials|key|pem)$' 2>/dev/null; then
    log_error "Credential files detected in staged changes!"
    echo "  These files should not be committed:"
    git diff --cached --name-only | grep -E '\.(env|credentials|key|pem)$'
fi

# Check for AWS credentials
if git diff --cached --name-only | grep -E '(aws.*credentials|\.aws/)' 2>/dev/null; then
    log_error "AWS credential files detected!"
fi

# Check for application.properties/yml with real values
if git diff --cached --name-only | grep -E 'application\.(properties|yml)$' 2>/dev/null; then
    log_warn "Application config files detected. Ensure they don't contain real credentials."
    git diff --cached --name-only | grep -E 'application\.(properties|yml)$'
fi

log_success "Secret check complete"
echo ""

# ============================================================================
# 2. CHECK FOR PERSONAL CONFIGURATION FILES
# ============================================================================
echo "🔧 Checking for personal configuration files..."

PERSONAL_PATTERNS=(
    ".idea/workspace.xml"
    ".vscode/settings.json"
    ".cursorrules"
    ".windsurfrules"
    "mcp.json"
    ".mcp.json"
    ".agents/"
    ".cursor/"
    ".claude/"
    ".windsurf/"
    "docker-compose.override.yml"
)

for pattern in "${PERSONAL_PATTERNS[@]}"; do
    if git diff --cached --name-only | grep -F "$pattern" 2>/dev/null; then
        log_warn "Personal config file detected: $pattern"
    fi
done

log_success "Personal config check complete"
echo ""

# ============================================================================
# 3. CHECK FOR BUILD ARTIFACTS
# ============================================================================
echo "📦 Checking for build artifacts..."

BUILD_PATTERNS=(
    "target/"
    "build/"
    "node_modules/"
    "*.class"
    "*.jar"
    "*.war"
)

for pattern in "${BUILD_PATTERNS[@]}"; do
    if git diff --cached --name-only | grep -F "$pattern" 2>/dev/null; then
        log_error "Build artifact detected: $pattern"
        echo "  These should not be committed. Check your .gitignore."
    fi
done

log_success "Build artifact check complete"
echo ""

# ============================================================================
# 4. CHECK FOR LARGE FILES
# ============================================================================
echo "📏 Checking for large files (>5MB)..."

# Get list of staged files with sizes
while IFS= read -r file; do
    if [ -f "$file" ]; then
        size=$(stat -f%z "$file" 2>/dev/null || stat -c%s "$file" 2>/dev/null)
        if [ "$size" -gt 5242880 ]; then  # 5MB
            log_warn "Large file detected: $file ($(numfmt --to=iec --suffix=B "$size" 2>/dev/null || echo "$size bytes"))"
        fi
    fi
done < <(git diff --cached --name-only)

log_success "Large file check complete"
echo ""

# ============================================================================
# 5. CHECK FOR PROPER FILE ENDINGS
# ============================================================================
echo "📝 Checking for proper line endings..."

# Check for CRLF in files that should have LF
SHOULD_BE_LF=(
    "*.java"
    "*.xml"
    "*.yml"
    "*.yaml"
    "*.sql"
    "*.sh"
    "*.proto"
)

for pattern in "${SHOULD_BE_LF[@]}"; do
    while IFS= read -r file; do
        if [ -f "$file" ]; then
            if file "$file" | grep -q "CRLF"; then
                log_warn "File has CRLF line endings (should be LF): $file"
            fi
        fi
    done < <(git diff --cached --name-only | grep -E "${pattern//\*/.*}")
done

log_success "Line ending check complete"
echo ""

# ============================================================================
# 6. CHECK FOR DEBUG CODE
# ============================================================================
echo "🐛 Checking for debug code..."

DEBUG_PATTERNS=(
    "console\.log"
    "System\.out\.println"
    "printStackTrace"
    "TODO:"
    "FIXME:"
    "XXX:"
    "HACK:"
    "DEBUG"
)

for pattern in "${DEBUG_PATTERNS[@]}"; do
    if git diff --cached | grep -E "$pattern" 2>/dev/null; then
        log_warn "Debug code detected: $pattern"
    fi
done

log_success "Debug code check complete"
echo ""

# ============================================================================
# 7. CHECK FOR HARDCODED IPs/URLs
# ============================================================================
echo "🌐 Checking for hardcoded IPs and URLs..."

# Check for IPs (excluding common local ones)
if git diff --cached | grep -E '[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}' | \
   grep -v -E '(127\.0\.0\.1|0\.0\.0\.0|localhost)' 2>/dev/null; then
    log_warn "Hardcoded IP addresses detected"
fi

# Check for production URLs
if git diff --cached | grep -E 'https?://(prod|production|api\.company\.com)' 2>/dev/null; then
    log_error "Production URLs detected in code!"
fi

log_success "IP/URL check complete"
echo ""

# ============================================================================
# 8. RUN MAVEN VALIDATION (if Java files changed)
# ============================================================================
if git diff --cached --name-only | grep '\.java$' > /dev/null; then
    echo "☕ Java files changed. Running Maven validation..."
    
    if [ -f "nexus-platform/pom.xml" ]; then
        cd nexus-platform
        if mvn validate -q; then
            log_success "Maven validation passed"
        else
            log_error "Maven validation failed"
        fi
        cd ..
    fi
    echo ""
fi

# ============================================================================
# 9. CHECK GIT CONFIG
# ============================================================================
echo "⚙️  Checking Git configuration..."

# Check for user name and email
if ! git config user.name > /dev/null; then
    log_error "Git user.name not configured!"
    echo "  Run: git config user.name 'Your Name'"
fi

if ! git config user.email > /dev/null; then
    log_error "Git user.email not configured!"
    echo "  Run: git config user.email 'your.email@example.com'"
fi

log_success "Git config check complete"
echo ""

# ============================================================================
# SUMMARY
# ============================================================================
echo "=========================================="
echo "Pre-Commit Check Summary"
echo "=========================================="
echo -e "Errors:   ${RED}$ERRORS${NC}"
echo -e "Warnings: ${YELLOW}$WARNINGS${NC}"
echo ""

if [ $ERRORS -gt 0 ]; then
    echo -e "${RED}❌ Pre-commit check FAILED${NC}"
    echo "Please fix the errors above before committing."
    exit 1
elif [ $WARNINGS -gt 0 ]; then
    echo -e "${YELLOW}⚠️  Pre-commit check passed with warnings${NC}"
    echo "Review the warnings above before proceeding."
    echo ""
    read -p "Continue with commit? (y/N): " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        exit 1
    fi
else
    echo -e "${GREEN}✅ Pre-commit check PASSED${NC}"
    echo "All checks passed! Safe to commit."
fi

exit 0
