#!/bin/bash
# Setup Git Hooks for NexusObserver
# Installs pre-commit checks automatically

set -e

GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
GIT_HOOKS_DIR="${REPO_ROOT}/.git/hooks"

echo "=========================================="
echo "Git Hooks Setup"
echo "=========================================="
echo ""

# Check if we're in a git repository
if [ ! -d "${REPO_ROOT}/.git" ]; then
    echo -e "${YELLOW}Warning:${NC} Not in a Git repository"
    exit 1
fi

# Create hooks directory if it doesn't exist
mkdir -p "${GIT_HOOKS_DIR}"

# Create pre-commit hook
echo -e "${GREEN}Installing pre-commit hook...${NC}"

cat > "${GIT_HOOKS_DIR}/pre-commit" << 'EOF'
#!/bin/bash
# Auto-generated pre-commit hook
# Runs security and quality checks before commit

SCRIPT_DIR="$(git rev-parse --show-toplevel)/scripts"

if [ -f "${SCRIPT_DIR}/pre-commit-check.sh" ]; then
    exec "${SCRIPT_DIR}/pre-commit-check.sh"
else
    echo "Warning: pre-commit-check.sh not found"
    exit 0
fi
EOF

chmod +x "${GIT_HOOKS_DIR}/pre-commit"
echo -e "${GREEN}✓${NC} Pre-commit hook installed"

# Create pre-push hook for additional checks
echo -e "${GREEN}Installing pre-push hook...${NC}"

cat > "${GIT_HOOKS_DIR}/pre-push" << 'EOF'
#!/bin/bash
# Auto-generated pre-push hook
# Additional checks before pushing

echo "Running pre-push checks..."

# Check if pushing to main/master
current_branch=$(git rev-parse --abbrev-ref HEAD)
if [ "$current_branch" = "main" ] || [ "$current_branch" = "master" ]; then
    echo "⚠️  Warning: Pushing directly to $current_branch"
    read -p "Are you sure? (y/N): " -n 1 -r
    echo
    if [[ ! $REPLY =~ ^[Yy]$ ]]; then
        echo "Push cancelled"
        exit 1
    fi
fi

echo "✓ Pre-push checks passed"
exit 0
EOF

chmod +x "${GIT_HOOKS_DIR}/pre-push"
echo -e "${GREEN}✓${NC} Pre-push hook installed"

echo ""
echo "=========================================="
echo "Git Hooks Installation Complete"
echo "=========================================="
echo ""
echo "Installed hooks:"
echo "  • pre-commit  - Security & quality checks"
echo "  • pre-push    - Branch protection"
echo ""
echo "To skip hooks (use sparingly):"
echo "  git commit --no-verify"
echo "  git push --no-verify"
echo ""

exit 0
