#!/usr/bin/env bash
set -euo pipefail

# Bootstrap both 'staging' and 'production' GitHub Environments using GitHub CLI (gh).
# Keeps staging active by default (ENABLE_PRODUCTION_DEPLOY=false).
#
# Usage:
#   ./scripts/setup-github-environments.sh <owner/repo> [reviewer-username]

REPO="${1:-}"
REVIEWER="${2:-}"

if [ -z "${REPO}" ]; then
  REPO=$(gh repo view --json nameWithOwner -q .nameWithOwner 2>/dev/null || true)
fi

if [ -z "${REPO}" ]; then
  echo "Usage: $0 <owner/repo> [reviewer-username]"
  exit 1
fi

echo "Creating GitHub environments for ${REPO}..."

# 1. Create 'staging' environment (active area — no manual approval gate)
gh api -X PUT "repos/${REPO}/environments/staging" \
  -H "Accept: application/vnd.github+json" \
  --input - <<'EOF'
{
  "wait_timer": 0,
  "prevent_self_review": false,
  "deployment_branch_policy": null
}
EOF
echo "✓ Created/updated 'staging' environment"

# 2. Create 'production' environment (protected with tag/branch policy & optional reviewer)
if [ -n "${REVIEWER}" ]; then
  USER_ID=$(gh api "users/${REVIEWER}" -q .id)
  gh api -X PUT "repos/${REPO}/environments/production" \
    -H "Accept: application/vnd.github+json" \
    --input - <<EOF
{
  "wait_timer": 0,
  "prevent_self_review": false,
  "reviewers": [
    {
      "type": "User",
      "id": ${USER_ID}
    }
  ],
  "deployment_branch_policy": {
    "protected_branches": false,
    "custom_branch_policies": true
  }
}
EOF
else
  gh api -X PUT "repos/${REPO}/environments/production" \
    -H "Accept: application/vnd.github+json" \
    --input - <<'EOF'
{
  "wait_timer": 0,
  "prevent_self_review": false,
  "deployment_branch_policy": {
    "protected_branches": false,
    "custom_branch_policies": true
  }
}
EOF
fi
echo "✓ Created/updated 'production' environment"

# Allow v*.*.* release tags to deploy to production when enabled
gh api -X POST "repos/${REPO}/environments/production/deployment-branch-policies" \
  -H "Accept: application/vnd.github+json" \
  -f name="v*" -f type="tag" >/dev/null 2>&1 || true

# 3. Default repository variable to keep staging active until ready for production
gh variable set ENABLE_PRODUCTION_DEPLOY --repo "${REPO}" --body "false"
echo "✓ Set ENABLE_PRODUCTION_DEPLOY=false (staging active)"

echo ""
echo "Next: add environment secrets:"
echo "  gh secret set KUBECONFIG_STAGING --repo ${REPO} --env staging < kubeconfig-staging.b64"
echo "  gh secret set KUBECONFIG_PRODUCTION --repo ${REPO} --env production < kubeconfig-prod.b64"
