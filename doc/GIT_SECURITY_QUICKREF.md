# Git Security Quick Reference Card

## 🚨 CRITICAL - Never Commit These

```
❌ .env, .env.local, .env.*
❌ application.properties (with real values)
❌ application.yml (with real values)
❌ *.key, *.pem, *.p12, *.jks
❌ credentials.json, secrets.yaml
❌ aws-credentials, gcp-key.json
❌ Password/API key strings in code
```

## ⚡ Quick Commands

### Setup (One-Time)
```bash
# Linux/macOS
./scripts/setup-git-hooks.sh

# Windows
.\scripts\setup-git-hooks.ps1
```

### Before Commit
```bash
# Run security checks
./scripts/pre-commit-check.sh      # Linux/macOS
.\scripts\pre-commit-check.ps1     # Windows

# View what will be committed
git diff --cached

# Check for secrets
git diff --cached | grep -i password
```

### If You Committed a Secret
```bash
# 1. DO NOT PUSH!
# 2. Reset last commit
git reset HEAD~1

# 3. Remove secret from file
# 4. Commit again
git commit -m "fix: remove hardcoded secret"

# 5. ROTATE THE SECRET IMMEDIATELY!
```

### Unstage Files
```bash
# Unstage specific file
git reset HEAD .env

# Unstage all
git reset HEAD

# Remove from Git, keep file
git rm --cached .env
```

## ✅ Safe to Commit

```
✅ *.java, *.kt, *.py, *.js
✅ *.sql (migrations)
✅ *.proto, *.xml, *.yml (templates)
✅ *.md, *.txt (docs)
✅ pom.xml, Dockerfile
✅ .example, .template files
```

## 🔍 Check Before Push

- [ ] No `.env` files: `git diff --cached --name-only | grep .env`
- [ ] No secrets in code: `git diff --cached | grep -i "password\|secret\|apikey"`
- [ ] No personal configs: `git status | grep -i ".cursor\|.agents\|.mcp"`
- [ ] No build artifacts: `git status | grep "target/"`
- [ ] Tests pass: `mvn verify`
- [ ] Commit message follows convention

## 📋 Commit Message Format

```
<type>(<scope>): <subject>

feat(auth): add OAuth2 login
fix(api): handle null pointer
docs(readme): update setup
test(unit): add integration tests
```

## 🆘 Emergency Commands

```bash
# Abort commit
Ctrl+C (during commit)

# Undo last commit (keep changes)
git reset HEAD~1

# Undo last commit (discard changes)
git reset --hard HEAD~1

# Skip pre-commit hook (use sparingly!)
git commit --no-verify
```

## 📞 Help

```bash
# View this guide
cat GIT_SECURITY_QUICKREF.md

# Full documentation
cat GIT_WORKFLOW.md

# Check gitignore
cat .gitignore
```

## 🔐 What's Protected by .gitignore

- **Secrets:** `.env`, `*.key`, `credentials.json`
- **Personal AI:** `.agents/`, `.cursor/`, `.claude/`, `.mcp.json`
- **Build:** `target/`, `*.class`, `node_modules/`
- **Data:** `*.db`, `*-data/`, `*.log`
- **IDE:** `.idea/`, `.vscode/settings.json`

---

**Remember:** When in doubt, run `./scripts/pre-commit-check.sh` before committing!
