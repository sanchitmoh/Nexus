# Git Workflow & Security Guidelines

## 🔒 Security-First Git Workflow

This document describes the Git workflow for NexusObserver, with a focus on security, preventing credential leaks, and maintaining code quality.

---

## 📋 Table of Contents

1. [Quick Start](#quick-start)
2. [Git Configuration](#git-configuration)
3. [What Gets Committed](#what-gets-committed)
4. [What Never Gets Committed](#what-never-gets-committed)
5. [Pre-Commit Checks](#pre-commit-checks)
6. [Branching Strategy](#branching-strategy)
7. [Commit Message Guidelines](#commit-message-guidelines)
8. [Security Checklist](#security-checklist)
9. [Troubleshooting](#troubleshooting)

---

## 🚀 Quick Start

### 1. Setup Git Hooks (One-Time)

**Linux/macOS:**
```bash
cd NexusObserver
./scripts/setup-git-hooks.sh
```

**Windows:**
```powershell
cd NexusObserver
.\scripts\setup-git-hooks.ps1
```

### 2. Configure Git Identity

```bash
git config user.name "Your Name"
git config user.email "your.email@example.com"

# Optional: Configure GPG signing
git config user.signingkey YOUR_GPG_KEY
git config commit.gpgsign true
```

### 3. Verify Setup

```bash
# Check gitignore is working
git status

# Should NOT show:
# - .env files
# - *.key files
# - application.properties
# - .agents/ directory
# - .cursor/ directory
# - target/ directories
```

---

## ⚙️ Git Configuration

### Recommended Global Settings

```bash
# Prevent committing on wrong branch
git config --global pull.rebase false

# Always show status in short format
git config --global status.short true

# Use diff-so-fancy for better diffs (optional)
git config --global core.pager "diff-so-fancy | less --tabs=4 -RFX"

# Auto-correct typos
git config --global help.autocorrect 1

# Set default branch name
git config --global init.defaultBranch main
```

### NexusObserver-Specific Settings

```bash
cd NexusObserver

# Ensure LF line endings (not CRLF)
git config core.autocrlf input

# Use .gitattributes for line ending control
git config core.eol lf

# Ignore file mode changes (chmod)
git config core.fileMode false
```

---

## ✅ What Gets Committed

### Source Code
- ✅ Java source files (`.java`)
- ✅ Proto definitions (`.proto`)
- ✅ SQL migrations (`V*.sql`)
- ✅ Shell scripts (`.sh`)
- ✅ Documentation (`.md`)
- ✅ Configuration **templates** (`.example`, `.template`)

### Configuration (Templates Only)
- ✅ `application.yml.template`
- ✅ `application.properties.example`
- ✅ `.env.example`
- ✅ `docker-compose.yml` (base)

### Build Files
- ✅ `pom.xml`
- ✅ `Dockerfile`
- ✅ `.dockerignore`
- ✅ `mvnw` (Maven wrapper)

### Documentation
- ✅ `README.md`
- ✅ `CONTRIBUTING.md`
- ✅ `docs/**/*.md`
- ✅ Architecture diagrams

---

## ❌ What Never Gets Committed

### 🔐 Secrets & Credentials (CRITICAL)

**Never commit these files:**
```
❌ .env
❌ .env.local
❌ .env.production
❌ application.properties  (with real values)
❌ application.yml         (with real values)
❌ *.key
❌ *.pem
❌ *.p12
❌ *.jks (Java keystores)
❌ credentials.json
❌ secrets.yaml
❌ aws-credentials
❌ gcp-key.json
```

**Never commit these patterns in code:**
```java
// ❌ BAD
String password = "MySecretPassword123";
String apiKey = "sk_live_abc123def456";
String token = "ghp_AbCdEf123456";

// ✅ GOOD
String password = System.getenv("DB_PASSWORD");
String apiKey = config.getString("api.key");
String token = vault.getSecret("github-token");
```

### 🛠️ Personal Configurations

**IDE & Editor Settings:**
```
❌ .idea/workspace.xml
❌ .vscode/settings.json
❌ .cursorrules
❌ .windsurfrules
```

**AI Agent Files:**
```
❌ .agents/              (personal agent configs)
❌ .cursor/              (Cursor AI settings)
❌ .claude/              (Claude settings)
❌ .windsurf/            (Windsurf settings)
❌ .mcp.json             (MCP server configs)
❌ skills-lock.json      (personal skills)
```

**Personal Notes:**
```
❌ TODO.md
❌ NOTES.md
❌ SCRATCH.md
❌ personal/
```

### 📦 Build Artifacts

```
❌ target/
❌ build/
❌ node_modules/
❌ *.class
❌ *.jar
❌ *.war
❌ dist/
```

### 🗃️ Data Files

```
❌ *.db
❌ *.sqlite
❌ *.log
❌ clickhouse-data/
❌ kafka-data/
❌ postgres-data/
```

---

## 🔍 Pre-Commit Checks

The pre-commit hook automatically runs these checks:

### 1. **Secret Detection**
- ✅ Scans for password patterns
- ✅ Checks for API keys
- ✅ Detects JWT tokens
- ✅ Finds credential files

### 2. **Configuration Files**
- ✅ Warns about `application.yml`
- ✅ Detects `.env` files
- ✅ Checks for personal configs

### 3. **Build Artifacts**
- ✅ Blocks `target/` directories
- ✅ Prevents `.class` files
- ✅ Stops `.jar` commits

### 4. **Code Quality**
- ✅ Detects `System.out.println`
- ✅ Finds `TODO` comments
- ✅ Warns about hardcoded IPs

### 5. **File Standards**
- ✅ Checks line endings (LF vs CRLF)
- ✅ Detects large files (>5MB)
- ✅ Validates file encodings

### Running Checks Manually

```bash
# Linux/macOS
./scripts/pre-commit-check.sh

# Windows
.\scripts\pre-commit-check.ps1

# Skip checks (use sparingly!)
git commit --no-verify -m "message"
```

---

## 🌿 Branching Strategy

### Branch Naming Convention

```
feature/user-auth          ✅ New features
bugfix/fix-login-error     ✅ Bug fixes
hotfix/security-patch      ✅ Urgent production fixes
refactor/cleanup-services  ✅ Code refactoring
docs/update-readme         ✅ Documentation
test/add-integration-tests ✅ Test additions
```

### Workflow

```bash
# 1. Create feature branch from main
git checkout main
git pull origin main
git checkout -b feature/new-feature

# 2. Make changes
git add file.java
git commit -m "feat: add new feature"

# 3. Keep branch updated
git fetch origin
git rebase origin/main

# 4. Push to remote
git push origin feature/new-feature

# 5. Create Pull Request on GitHub
# 6. After approval, merge to main
```

### Protected Branches

- `main` - Production-ready code
- `develop` - Integration branch (if used)

**Rules:**
- ❌ No direct commits to `main`
- ✅ All changes via Pull Requests
- ✅ Require 1+ approvals
- ✅ CI checks must pass

---

## 📝 Commit Message Guidelines

### Format

```
<type>(<scope>): <subject>

<body>

<footer>
```

### Types

| Type | Description | Example |
|------|-------------|---------|
| `feat` | New feature | `feat(auth): add OAuth2 login` |
| `fix` | Bug fix | `fix(api): handle null pointer in query` |
| `docs` | Documentation | `docs(readme): update installation steps` |
| `style` | Code style | `style(java): format with google-java-format` |
| `refactor` | Code refactoring | `refactor(db): extract query builder` |
| `test` | Add tests | `test(unit): add alert engine tests` |
| `chore` | Maintenance | `chore(deps): update Spring Boot to 3.4.6` |
| `perf` | Performance | `perf(query): optimize ClickHouse query` |
| `ci` | CI/CD changes | `ci(github): add k6 contract tests` |
| `build` | Build system | `build(maven): add flyway plugin` |

### Examples

**Good:**
```
feat(ingestion): add rate limiting with Redis

Implements token bucket rate limiting using Redis Lua scripts.
Configurable per-tenant quotas with burst multiplier.

Closes #123
```

**Good:**
```
fix(clickhouse): prevent connection leak

Added proper connection pool management and try-with-resources
blocks to ensure connections are closed after queries.

Fixes #456
```

**Bad:**
```
❌ fixed bug
❌ WIP
❌ asdfasdf
❌ update
```

---

## 🔒 Security Checklist

### Before Every Commit

- [ ] Run pre-commit checks: `./scripts/pre-commit-check.sh`
- [ ] No `.env` files staged: `git diff --cached --name-only | grep .env`
- [ ] No `application.yml` with real credentials
- [ ] No hardcoded passwords or API keys
- [ ] No personal configuration files (`.cursorrules`, `.mcp.json`)
- [ ] No build artifacts (`target/`, `*.class`)
- [ ] No database files (`*.db`, `*.sqlite`)
- [ ] No large files (>5MB)

### Before Every Push

- [ ] Rebase on latest main: `git pull --rebase origin main`
- [ ] All tests pass: `mvn verify`
- [ ] No conflicts
- [ ] Commit messages follow convention
- [ ] No WIP or temporary commits

### After Accidental Secret Commit

**If you commit a secret by mistake:**

```bash
# 1. DO NOT PUSH!

# 2. Remove the secret from the commit
git reset HEAD~1

# 3. Remove the secret from the file
vim the-file-with-secret

# 4. Stage and commit properly
git add the-file
git commit -m "fix: remove hardcoded secret"

# 5. Rotate the exposed secret immediately!
```

**If you already pushed:**

```bash
# 1. Rotate the secret IMMEDIATELY
# 2. Force push (if no one else has pulled)
git reset HEAD~1
git push --force-with-lease

# 3. If others have pulled, notify team and rotate secrets
```

---

## 🛠️ Troubleshooting

### Problem: Pre-commit hook fails with "permission denied"

```bash
# Linux/macOS
chmod +x .git/hooks/pre-commit
chmod +x scripts/pre-commit-check.sh

# Re-run setup
./scripts/setup-git-hooks.sh
```

### Problem: "CRLF will be replaced by LF" warnings

```bash
# Configure Git for LF line endings
git config core.autocrlf input

# Re-checkout files
git checkout -- .

# Or fix specific file
dos2unix path/to/file
```

### Problem: Accidentally staged secret files

```bash
# Unstage specific file
git reset HEAD .env

# Unstage all files
git reset HEAD

# Remove from Git but keep file
git rm --cached .env

# Ensure .gitignore is updated
echo ".env" >> .gitignore
```

### Problem: Large file blocking push

```bash
# Remove large file from history (use with caution!)
git filter-branch --tree-filter 'rm -f large-file' HEAD

# Or rewrite history (preferred)
git filter-repo --path large-file --invert-paths
```

### Problem: Want to skip pre-commit checks

```bash
# Skip for one commit (use sparingly!)
git commit --no-verify -m "message"

# Better: Fix the issues flagged by checks
./scripts/pre-commit-check.sh
# Address each issue
git add fixed-files
git commit -m "fix: address pre-commit issues"
```

---

## 📚 Additional Resources

### Git Commands Reference

```bash
# View what would be committed
git diff --cached

# View what's ignored
git status --ignored

# Check what's tracked
git ls-files

# Find who changed a line
git blame file.java

# Search commit history
git log --grep="pattern"

# View file history
git log --follow -- file.java
```

### Aliases (Add to `~/.gitconfig`)

```ini
[alias]
    st = status -sb
    co = checkout
    br = branch
    ci = commit
    unstage = reset HEAD --
    last = log -1 HEAD
    visual = log --oneline --graph --decorate --all
    aliases = config --get-regexp alias
```

---

## ✅ Summary Checklist

### Daily Workflow

1. ✅ Pull latest changes: `git pull origin main`
2. ✅ Create feature branch: `git checkout -b feature/name`
3. ✅ Make changes and commit often
4. ✅ Run tests: `mvn verify`
5. ✅ Push branch: `git push origin feature/name`
6. ✅ Create Pull Request
7. ✅ Address review comments
8. ✅ Merge after approval

### Weekly Maintenance

1. ✅ Review and close stale branches
2. ✅ Update dependencies: `mvn versions:display-dependency-updates`
3. ✅ Check for secrets: `git log -p | grep -i password`
4. ✅ Clean up local branches: `git branch -d merged-branch`

---

## 🔐 Security Contact

If you discover a security vulnerability, please email:
- security@nexusobserver.example.com

**Do NOT create a public GitHub issue for security vulnerabilities.**

---

## 📖 References

- [Git Documentation](https://git-scm.com/doc)
- [Conventional Commits](https://www.conventionalcommits.org/)
- [GitHub Flow](https://guides.github.com/introduction/flow/)
- [Semantic Versioning](https://semver.org/)
- [Keep a Changelog](https://keepachangelog.com/)

---

**Last Updated:** July 16, 2026  
**Version:** 1.0
