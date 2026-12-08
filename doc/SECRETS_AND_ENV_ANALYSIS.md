# NexusObserver - Environment Variables & Secrets Analysis

## Executive Summary

This document provides a comprehensive analysis of environment variables, secret management, and configuration handling across the NexusObserver platform.

## 1. Local Development Environment (.env)

### Location
- **Primary**: `c:\NexusObserver\.env` (gitignored)
- **Template**: `c:\NexusObserver\.env.example` (version controlled)

### Environment Variables Defined

#### 1.1 GitHub & CI/CD Configuration
```bash
GITHUB_REPO=sanchitmoh/Nexus
ACTIVE_ENVIRONMENT=staging|production
ENABLE_PRODUCTION_DEPLOY=false|true
```

#### 1.2 Kubernetes Configuration (Base64 Encoded)
```bash
# Base64-encoded kubeconfig files for GitHub Environment secrets
KUBECONFIG_STAGING=<base64-encoded-kubeconfig>
KUBECONFIG_PRODUCTION=<base64-encoded-kubeconfig>

# Generate on Windows:
# [Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\.kube\config"))
```

#### 1.3 Notification Services
```bash
SLACK_WEBHOOK_URL=<slack-incoming-webhook-url>
```

#### 1.4 Infrastructure Database Credentials

**PostgreSQL**:
```bash
POSTGRES_DB=nexus
POSTGRES_USER=nexus
POSTGRES_PASSWORD=change_me_postgres_password
```

**ClickHouse**:
```bash
CLICKHOUSE_DB=nexus
CLICKHOUSE_USER=default
CLICKHOUSE_PASSWORD=change_me_clickhouse_password
```

**Redis**:
```bash
REDIS_PASSWORD=change_me_redis_password
```

**Neo4j**:
```bash
NEO4J_PASSWORD=change_me_neo4j_password
```

#### 1.5 Object Storage (MinIO)
```bash
MINIO_ACCESS_KEY=nexus
MINIO_SECRET_KEY=change_me_minio_secret_key
```

#### 1.6 AI/LLM Services
```bash
LITELLM_MASTER_KEY=sk-nexus-dev
OPENAI_API_KEY=<openai-api-key>
ANTHROPIC_API_KEY=<anthropic-api-key>
OLLAMA_API_BASE=http://ollama:11434
```

#### 1.7 Feature Flags
```bash
FLAGSMITH_SERVER_KEY=<flagsmith-server-api-key>
```

---

## 2. Docker Compose Environment

### File Location
`c:\NexusObserver\nexus-platform\docker-compose.base.yml`

### How Secrets Are Used

Docker Compose references `.env` file variables using `${VAR_NAME:-default_value}` syntax:

#### 2.1 LiteLLM Proxy Service
```yaml
litellm-proxy:
  environment:
    LITELLM_MASTER_KEY: ${LITELLM_MASTER_KEY:-sk-nexus-dev}
    OPENAI_API_KEY: ${OPENAI_API_KEY:-}
    ANTHROPIC_API_KEY: ${ANTHROPIC_API_KEY:-}
    OLLAMA_API_BASE: ${OLLAMA_API_BASE:-http://ollama:11434}
```

#### 2.2 AI Orchestrator Services
```yaml
ai-orchestrator:
  environment:
    AI_ORCHESTRATOR_LITELLM_API_KEY: ${LITELLM_MASTER_KEY:-sk-nexus-dev}
    AI_ORCHESTRATOR_FLAGSMITH_SERVER_KEY: ${FLAGSMITH_SERVER_KEY:-}
```

#### 2.3 Vector Indexer Service
```yaml
vector-indexer:
  environment:
    VECTOR_INDEXER_LITELLM_API_KEY: ${LITELLM_MASTER_KEY:-sk-nexus-dev}
```

### Hardcoded Development Secrets (Local Only)
These are **hardcoded in docker-compose.base.yml** for local development:

```yaml
# PostgreSQL
POSTGRES_PASSWORD: nexus_dev

# MinIO
MINIO_ROOT_PASSWORD: nexus_dev_secret

# Neo4j
NEO4J_AUTH: neo4j/nexus_dev

# Temporal
POSTGRES_PWD: nexus_dev

# Flagsmith
SECRET_KEY: nexus_flagsmith_dev_secret
```

**⚠️ Warning**: These are development-only secrets and should **NEVER** be used in staging/production.

---

## 3. Kubernetes (Helm) Secret Management

### Secret Template Location
`c:\NexusObserver\nexus-platform\helm\charts\nexus-platform\templates\secrets.yaml`

### How Secrets Are Managed

Helm templates generate Kubernetes secrets from values provided at deployment time:

```yaml
apiVersion: v1
kind: Secret
metadata:
  name: {{ include "nexus-platform.fullname" . }}-secrets
type: Opaque
stringData:
  # PostgreSQL
  postgres-username: {{ .Values.global.postgres.user | quote }}
  postgres-password: {{ .Values.secrets.postgresPassword | default (randAlphaNum 32) | quote }}
  
  # ClickHouse
  clickhouse-username: {{ .Values.global.clickhouse.user | quote }}
  clickhouse-password: {{ .Values.secrets.clickhousePassword | default (randAlphaNum 32) | quote }}
  
  # Redis (if auth enabled)
  redis-password: {{ .Values.secrets.redisPassword | default (randAlphaNum 32) | quote }}
  
  # MinIO/S3
  minio-access-key: {{ .Values.secrets.minioAccessKey | default "nexus" | quote }}
  minio-secret-key: {{ .Values.secrets.minioSecretKey | default (randAlphaNum 32) | quote }}
  
  # AI Services
  litellm-master-key: {{ .Values.secrets.litellmMasterKey | default (printf "sk-nexus-%s" (randAlphaNum 24)) | quote }}
  openai-api-key: {{ .Values.secrets.openaiApiKey | default "" | quote }}
  anthropic-api-key: {{ .Values.secrets.anthropicApiKey | default "" | quote }}
  
  # Flagsmith
  flagsmith-server-key: {{ .Values.secrets.flagsmithServerKey | default (randAlphaNum 40) | quote }}
  
  # Neo4j
  neo4j-password: {{ .Values.secrets.neo4jPassword | default "nexus_dev" | quote }}
```

### Auto-Generation Behavior
- If a secret value is not provided via `.Values.secrets.*`, Helm auto-generates a random 32-character alphanumeric string
- **⚠️ Warning**: Auto-generated secrets change on every `helm upgrade` unless values are persisted

### Helm Values Files

#### Base Values
`nexus-platform/helm/charts/nexus-platform/values.yaml`

#### Environment-Specific Values
- `values-staging.yaml` - Staging environment overrides
- `values-production.yaml` - Production environment overrides

---

## 4. GitHub Actions CI/CD Secret Management

### Workflow File
`.github/workflows/04-production-cicd.yml`

### GitHub Secrets Used

#### Repository-Level Variables
```yaml
vars.ENABLE_PRODUCTION_DEPLOY  # Controls production deployment gate
```

#### Environment-Scoped Secrets

**Staging Environment**:
```yaml
secrets.KUBECONFIG_STAGING     # Base64-encoded kubeconfig for staging cluster
secrets.SLACK_WEBHOOK_URL      # Slack notification webhook
```

**Production Environment**:
```yaml
secrets.KUBECONFIG_PRODUCTION  # Base64-encoded kubeconfig for production cluster
secrets.SLACK_WEBHOOK_URL      # Slack notification webhook
```

### Secret Synchronization Scripts

#### Setup GitHub Environments
**Script**: `scripts/setup-github-environments.ps1`

Creates GitHub environments with optional reviewers:
```powershell
.\scripts\setup-github-environments.ps1 -Repo "sanchitmoh/Nexus"
.\scripts\setup-github-environments.ps1 -Repo "sanchitmoh/Nexus" -Reviewer "octocat"
```

**What it does**:
1. Creates `staging` and `production` GitHub environments
2. Sets `ENABLE_PRODUCTION_DEPLOY=false` (keeps staging active)
3. Optionally adds required reviewers for production deployments
4. Configures deployment branch policies (tags `v*` for production)

#### Sync Secrets from .env to GitHub
**Script**: `scripts/sync-github-secrets.ps1`

Uploads secrets from `.env` to GitHub Environments:
```powershell
.\scripts\sync-github-secrets.ps1 -Env staging
.\scripts\sync-github-secrets.ps1 -Env production
.\scripts\sync-github-secrets.ps1 -Env all
```

**What it syncs**:
- `KUBECONFIG_STAGING` → staging environment secret
- `KUBECONFIG_PRODUCTION` → production environment secret
- `SLACK_WEBHOOK_URL` → both environments
- `ENABLE_PRODUCTION_DEPLOY` → repository variable

---

## 5. Git Security & Secret Protection

### .gitignore Protection

**Location**: `c:\NexusObserver\.gitignore`

### Critical Patterns That Prevent Secret Leaks

```gitignore
# Environment files
.env
.env.*
!.env.example
!.env.template

# Credentials and keys
*.key
*.pem
*.p12
*.pfx
*.keystore
*.jks
*.crt
*.cer
secrets/
credentials/
.secrets/
.credentials/

# Cloud provider credentials
.aws/
.azure/
.gcloud/
gcp-key.json
aws-credentials
azure-credentials

# Kubernetes secrets
*-secret.yaml
*-secrets.yaml
kube-config
kubeconfig

# Database credentials
.pgpass
.my.cnf

# Personal AI & tool configurations
.agents/
.cursor/
.kiro/
.mcp.json
mcp.json
**/.kiro/settings/mcp.json
```

### Pre-Commit Hooks
**Setup Scripts**:
- Linux/macOS: `scripts/setup-git-hooks.sh`
- Windows: `scripts/setup-git-hooks.ps1`

**What they block**:
- ✅ `.env` files
- ✅ Secrets, credentials, API keys
- ✅ Personal AI configs (`.cursor/`, `.agents/`, `.kiro/`)
- ✅ Build artifacts
- ✅ Kubeconfig files

---

## 6. Secret Management Best Practices in This Project

### ✅ What's Done Well

1. **Separation of Concerns**:
   - Development secrets hardcoded in docker-compose (safe, local-only)
   - Staging/Production secrets managed via GitHub Environments
   - Kubernetes secrets generated via Helm templates

2. **Template-Based Approach**:
   - `.env.example` provides a complete template
   - All secret keys documented with comments
   - Default values only for development

3. **Automated Secret Sync**:
   - PowerShell scripts automate GitHub environment setup
   - One-command secret synchronization from `.env` to GitHub

4. **Git Protection**:
   - Comprehensive `.gitignore` prevents 25+ types of sensitive files
   - Pre-commit hooks enforce secret scanning
   - Multiple layers of defense

5. **Base64 Encoding for Kubeconfigs**:
   - Kubeconfigs encoded before storing in GitHub secrets
   - Prevents binary file issues in secret storage

### ⚠️ Potential Improvements

1. **Helm Secret Management**:
   - Consider using **External Secrets Operator** to sync from HashiCorp Vault or AWS Secrets Manager
   - Current random secret generation on each upgrade can break existing deployments

2. **Secret Rotation**:
   - No automated rotation policy documented
   - Consider implementing time-based rotation for API keys

3. **Secret Encryption at Rest**:
   - GitHub Secrets are encrypted by GitHub
   - Consider using **SOPS** (Secrets OPerationS) for encrypting Helm values files in Git

4. **Principle of Least Privilege**:
   - Document which services need which secrets
   - Consider per-service secret scoping in Kubernetes (currently one shared secret)

5. **Secret Validation**:
   - Add validation scripts to test if secrets are valid before deployment
   - Implement health checks that verify connectivity with credentials

---

## 7. Where to Find Secrets (Quick Reference)

### For Local Development
1. **Copy template**: `cp .env.example .env`
2. **Edit secrets**: Open `.env` in your editor
3. **Start services**: `docker-compose -f nexus-platform/docker-compose.base.yml up -d`

### For Staging Deployment
1. **Configure .env** with:
   - `KUBECONFIG_STAGING` (base64-encoded kubeconfig)
   - `SLACK_WEBHOOK_URL` (optional)
2. **Setup GitHub environments**:
   ```powershell
   .\scripts\setup-github-environments.ps1 -Repo "sanchitmoh/Nexus"
   ```
3. **Sync secrets to GitHub**:
   ```powershell
   .\scripts\sync-github-secrets.ps1 -Env staging
   ```
4. **Push to `main` branch** - CI/CD auto-deploys to staging

### For Production Deployment
1. **Configure .env** with:
   - `KUBECONFIG_PRODUCTION` (base64-encoded kubeconfig)
   - `ENABLE_PRODUCTION_DEPLOY=true`
2. **Sync secrets**:
   ```powershell
   .\scripts\sync-github-secrets.ps1 -Env production
   ```
3. **Tag a release**:
   ```bash
   git tag -a v1.0.0 -m "Release v1.0.0"
   git push origin v1.0.0
   ```
4. **GitHub Actions** will deploy with approval gate (if reviewer configured)

---

## 8. Secret Management Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────┐
│                      SECRET SOURCES                             │
├─────────────────────────────────────────────────────────────────┤
│                                                                 │
│  .env (Local)          GitHub Secrets        Helm Values       │
│  ↓                     ↓                     ↓                 │
│  Docker Compose ─────→ CI/CD Pipeline ─────→ Kubernetes        │
│  (Dev Environment)     (Build & Deploy)      (Staging/Prod)    │
│                                                                 │
└─────────────────────────────────────────────────────────────────┘

ENVIRONMENT FLOW:
┌──────────────┐    ┌──────────────┐    ┌──────────────┐
│              │    │              │    │              │
│ Development  │───→│   Staging    │───→│  Production  │
│              │    │              │    │              │
│ .env file    │    │  GitHub      │    │  GitHub      │
│ docker-      │    │  Environment │    │  Environment │
│ compose      │    │  Secrets     │    │  Secrets +   │
│              │    │              │    │  Approval    │
└──────────────┘    └──────────────┘    └──────────────┘
```

---

## 9. Security Checklist

Before deploying to staging/production, ensure:

- [ ] All secrets in `.env` have been changed from default values
- [ ] `.env` file is **never** committed to Git
- [ ] Pre-commit hooks are installed (`setup-git-hooks.ps1`)
- [ ] Kubeconfigs are base64-encoded before uploading to GitHub
- [ ] `ENABLE_PRODUCTION_DEPLOY=false` until production is ready
- [ ] Slack webhook configured for deployment notifications
- [ ] GitHub environment protection rules configured (reviewers for production)
- [ ] All AI API keys have spending limits configured
- [ ] Database passwords are strong (20+ characters, mixed case, symbols)
- [ ] MinIO/S3 credentials are unique per environment
- [ ] Neo4j password is changed from default `nexus_dev`

---

## 10. Troubleshooting

### "Secret not found" errors in CI/CD

**Problem**: GitHub Actions can't find `KUBECONFIG_STAGING` or `KUBECONFIG_PRODUCTION`

**Solution**:
1. Run the sync script:
   ```powershell
   .\scripts\sync-github-secrets.ps1 -Env staging
   ```
2. Verify in GitHub UI: **Settings → Environments → staging → Secrets**

### Helm deployment fails with authentication errors

**Problem**: Kubernetes secrets are invalid or regenerated

**Solution**:
1. Check Helm values file has correct secret values
2. Use `--reuse-values` flag to preserve existing secrets:
   ```bash
   helm upgrade nexus-staging ./chart --reuse-values
   ```

### Docker Compose services can't connect to databases

**Problem**: Missing or incorrect `.env` file

**Solution**:
1. Copy template: `cp .env.example .env`
2. Verify environment variable injection:
   ```powershell
   docker-compose -f docker-compose.base.yml config
   ```

---

## 11. References

### Documentation Files
- `.env.example` - Complete environment variable template
- `README.md` - Quick start guide mentions .env setup
- `.gitignore` - Comprehensive secret exclusion patterns

### Scripts
- `scripts/setup-github-environments.ps1` - Create GitHub environments
- `scripts/sync-github-secrets.ps1` - Sync .env secrets to GitHub
- `scripts/setup-git-hooks.ps1` - Install pre-commit secret scanning

### Configuration Files
- `docker-compose.base.yml` - Local development secret injection
- `helm/charts/nexus-platform/templates/secrets.yaml` - Kubernetes secret template
- `helm/charts/nexus-platform/values.yaml` - Helm configuration base
- `.github/workflows/04-production-cicd.yml` - CI/CD secret usage

### External Secret Stores (Future Consideration)
- **HashiCorp Vault** - Centralized secret management
- **AWS Secrets Manager** - Cloud-native secret rotation
- **External Secrets Operator** - Kubernetes-native secret sync
- **SOPS** - Encrypted secrets in Git

---

**Last Updated**: 2025-01-30  
**Maintainer**: Platform Team  
**Applies To**: NexusObserver Platform v1.0+
