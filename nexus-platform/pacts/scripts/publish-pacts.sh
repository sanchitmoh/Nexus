#!/bin/bash
set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

echo "=========================================="
echo "  Publish Pacts to Broker                "
echo "=========================================="
echo ""

# Navigate to pacts directory
SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
PACTS_DIR="$( cd "$SCRIPT_DIR/.." && pwd )"
cd "$PACTS_DIR"

# Configuration
PACT_BROKER_BASE_URL="${PACT_BROKER_BASE_URL:-http://localhost:9292}"
PACT_BROKER_TOKEN="${PACT_BROKER_TOKEN:-}"
PACT_BROKER_USERNAME="${PACT_BROKER_USERNAME:-}"
PACT_BROKER_PASSWORD="${PACT_BROKER_PASSWORD:-}"
CONSUMER_VERSION="${CONSUMER_VERSION:-$(git rev-parse --short HEAD 2>/dev/null || echo 'dev')}"
BRANCH="${BRANCH:-$(git rev-parse --abbrev-ref HEAD 2>/dev/null || echo 'main')}"

# Check if pact files exist
PACT_COUNT=$(ls -1 pacts/*.json 2>/dev/null | wc -l)
if [ $PACT_COUNT -eq 0 ]; then
    echo -e "${RED}✗ No pact files found in pacts/ directory${NC}"
    echo ""
    echo "Please run consumer tests first:"
    echo "  ./scripts/run-consumer-tests.sh"
    echo ""
    exit 1
fi

echo -e "${BLUE}Configuration:${NC}"
echo "  Broker URL: $PACT_BROKER_BASE_URL"
echo "  Consumer Version: $CONSUMER_VERSION"
echo "  Branch: $BRANCH"
echo "  Pact Files: $PACT_COUNT"
echo ""

# Check if Pact Broker CLI is installed
if ! command -v pact-broker &> /dev/null; then
    echo -e "${YELLOW}⚠ Pact Broker CLI not found${NC}"
    echo ""
    echo "Installing pact_broker gem..."
    gem install pact_broker-client
    echo ""
fi

# Build authentication arguments
AUTH_ARGS=""
if [ -n "$PACT_BROKER_TOKEN" ]; then
    AUTH_ARGS="--bearer-token $PACT_BROKER_TOKEN"
elif [ -n "$PACT_BROKER_USERNAME" ] && [ -n "$PACT_BROKER_PASSWORD" ]; then
    AUTH_ARGS="--username $PACT_BROKER_USERNAME --password $PACT_BROKER_PASSWORD"
fi

# Publish each pact file
echo "Publishing pacts..."
echo ""

SUCCESS_COUNT=0
FAIL_COUNT=0

for PACT_FILE in pacts/*.json; do
    FILENAME=$(basename "$PACT_FILE")
    echo -e "${YELLOW}→ Publishing $FILENAME...${NC}"
    
    # Extract consumer and provider names from filename
    # Expected format: consumer-provider.json
    CONSUMER=$(echo "$FILENAME" | cut -d'-' -f1)
    PROVIDER=$(echo "$FILENAME" | cut -d'-' -f2 | cut -d'.' -f1)
    
    # Publish using pact-broker CLI
    if pact-broker publish "$PACT_FILE" \
        --consumer-app-version "$CONSUMER_VERSION" \
        --branch "$BRANCH" \
        --broker-base-url "$PACT_BROKER_BASE_URL" \
        $AUTH_ARGS \
        --tag "$BRANCH" \
        --tag "$(echo $BRANCH | sed 's/\//-/g')" 2>&1; then
        
        echo -e "${GREEN}  ✓ Published successfully${NC}"
        SUCCESS_COUNT=$((SUCCESS_COUNT + 1))
    else
        echo -e "${RED}  ✗ Failed to publish${NC}"
        FAIL_COUNT=$((FAIL_COUNT + 1))
    fi
    echo ""
done

# Summary
echo "=========================================="
echo "  Publication Summary"
echo "=========================================="
echo -e "Success: ${GREEN}$SUCCESS_COUNT${NC}"
echo -e "Failed:  ${RED}$FAIL_COUNT${NC}"
echo ""

if [ $FAIL_COUNT -eq 0 ]; then
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    echo -e "${GREEN}✓ All pacts published successfully!${NC}"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    echo ""
    echo "View your pacts:"
    echo "  $PACT_BROKER_BASE_URL"
    echo ""
    echo "Verify a provider can be deployed:"
    echo "  pact-broker can-i-deploy \\"
    echo "    --pacticipant <provider-name> \\"
    echo "    --version <version> \\"
    echo "    --to-environment production \\"
    echo "    --broker-base-url $PACT_BROKER_BASE_URL \\"
    echo "    $AUTH_ARGS"
    echo ""
    exit 0
else
    echo -e "${RED}✗ Some pacts failed to publish${NC}"
    echo ""
    echo "Troubleshooting:"
    echo "  1. Verify PACT_BROKER_BASE_URL is correct"
    echo "  2. Check authentication credentials"
    echo "  3. Ensure pact broker is running and accessible"
    echo "  4. Review error messages above"
    echo ""
    echo "Environment variables:"
    echo "  PACT_BROKER_BASE_URL - Broker URL (default: http://localhost:9292)"
    echo "  PACT_BROKER_TOKEN - Bearer token for authentication"
    echo "  PACT_BROKER_USERNAME - Basic auth username"
    echo "  PACT_BROKER_PASSWORD - Basic auth password"
    echo "  CONSUMER_VERSION - Version tag (default: git commit SHA)"
    echo "  BRANCH - Git branch name (default: current branch)"
    echo ""
    exit 1
fi
