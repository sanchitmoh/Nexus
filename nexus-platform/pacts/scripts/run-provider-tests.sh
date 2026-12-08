#!/bin/bash
set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

echo "=========================================="
echo "  Pact Provider Verification Tests       "
echo "=========================================="
echo ""

# Function to print colored output
print_status() {
    if [ $1 -eq 0 ]; then
        echo -e "${GREEN}✓ $2${NC}"
    else
        echo -e "${RED}✗ $2${NC}"
        return 1
    fi
}

# Navigate to pacts directory
SCRIPT_DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
PACTS_DIR="$( cd "$SCRIPT_DIR/.." && pwd )"
cd "$PACTS_DIR"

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

echo -e "${BLUE}Found $PACT_COUNT pact file(s) to verify${NC}"
echo ""

# Track overall success
OVERALL_SUCCESS=0

# Test 1: ClickHouse Provider Verification
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "1. ClickHouse Provider Verification"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
if ls pacts/*clickhouse*.json 1> /dev/null 2>&1; then
    echo -e "${YELLOW}  Verifying ClickHouse satisfies consumer contracts...${NC}"
    cd providers/clickhouse
    mvn clean verify -q
    TEST_RESULT=$?
    cd ../..
    print_status $TEST_RESULT "ClickHouse provider verification"
    OVERALL_SUCCESS=$((OVERALL_SUCCESS + TEST_RESULT))
else
    echo -e "${YELLOW}  ⊘ No ClickHouse pacts found, skipping${NC}"
fi
echo ""

# Test 2: Kafka Provider Verification
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "2. Kafka Provider Verification"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
if ls pacts/*kafka*.json 1> /dev/null 2>&1; then
    echo -e "${YELLOW}  Verifying Kafka satisfies consumer contracts...${NC}"
    cd providers/kafka
    mvn clean verify -q
    TEST_RESULT=$?
    cd ../..
    print_status $TEST_RESULT "Kafka provider verification"
    OVERALL_SUCCESS=$((OVERALL_SUCCESS + TEST_RESULT))
else
    echo -e "${YELLOW}  ⊘ No Kafka pacts found, skipping${NC}"
fi
echo ""

# Test 3: Milvus Provider Verification
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "3. Milvus Provider Verification"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
if ls pacts/*milvus*.json 1> /dev/null 2>&1; then
    echo -e "${YELLOW}  Verifying Milvus satisfies consumer contracts...${NC}"
    cd providers/milvus
    mvn clean verify -q
    TEST_RESULT=$?
    cd ../..
    print_status $TEST_RESULT "Milvus provider verification"
    OVERALL_SUCCESS=$((OVERALL_SUCCESS + TEST_RESULT))
else
    echo -e "${YELLOW}  ⊘ No Milvus pacts found, skipping${NC}"
fi
echo ""

# Summary
echo "=========================================="
echo "  Provider Verification Summary"
echo "=========================================="

if [ $OVERALL_SUCCESS -eq 0 ]; then
    echo -e "${GREEN}✓ All provider verifications passed!${NC}"
    echo ""
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    echo -e "${GREEN}Contract compatibility confirmed ✓${NC}"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    echo ""
    echo "What this means:"
    echo "  • Query API can safely consume from ClickHouse"
    echo "  • Ingestion Gateway can safely produce to Kafka"
    echo "  • Vector Indexer can safely interact with Milvus"
    echo ""
    echo "Next steps:"
    echo "  1. Publish pacts to broker: ./scripts/publish-pacts.sh"
    echo "  2. Deploy services with confidence!"
    echo ""
    exit 0
else
    echo -e "${RED}✗ Some provider verifications failed${NC}"
    echo ""
    echo "Failures detected: $OVERALL_SUCCESS"
    echo ""
    echo "Troubleshooting:"
    echo "  1. Check provider state handlers match consumer expectations"
    echo "  2. Verify provider response format matches contract"
    echo "  3. Review test logs for specific errors"
    echo "  4. Update contract or provider implementation"
    echo ""
    exit 1
fi
