#!/bin/bash
set -e

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

echo "=========================================="
echo "  Pact Consumer Tests for NexusObserver  "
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

# Create output directory for generated pacts
mkdir -p pacts
rm -f pacts/*.json

echo "Running consumer tests..."
echo ""

# Test 1: Query API -> ClickHouse
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "1. Query API → ClickHouse Contract"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
cd consumers/query-api
mvn clean test -q
TEST_RESULT=$?
cd ../..
print_status $TEST_RESULT "Query API consumer tests"

if [ $TEST_RESULT -eq 0 ]; then
    # Copy generated pact files
    if [ -d "consumers/query-api/target/pacts" ]; then
        cp consumers/query-api/target/pacts/*.json pacts/ 2>/dev/null || true
        echo -e "${YELLOW}  → Pact files copied to pacts/ directory${NC}"
    fi
fi
echo ""

# Test 2: Ingestion Gateway -> Kafka
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "2. Ingestion Gateway → Kafka Contract"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
cd consumers/ingestion-gateway
mvn clean test -q
TEST_RESULT=$?
cd ../..
print_status $TEST_RESULT "Ingestion Gateway consumer tests"

if [ $TEST_RESULT -eq 0 ]; then
    if [ -d "consumers/ingestion-gateway/target/pacts" ]; then
        cp consumers/ingestion-gateway/target/pacts/*.json pacts/ 2>/dev/null || true
        echo -e "${YELLOW}  → Pact files copied to pacts/ directory${NC}"
    fi
fi
echo ""

# Test 3: Vector Indexer -> Milvus
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "3. Vector Indexer → Milvus Contract"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
cd consumers/vector-indexer
mvn clean test -q
TEST_RESULT=$?
cd ../..
print_status $TEST_RESULT "Vector Indexer consumer tests"

if [ $TEST_RESULT -eq 0 ]; then
    if [ -d "consumers/vector-indexer/target/pacts" ]; then
        cp consumers/vector-indexer/target/pacts/*.json pacts/ 2>/dev/null || true
        echo -e "${YELLOW}  → Pact files copied to pacts/ directory${NC}"
    fi
fi
echo ""

# Summary
echo "=========================================="
echo "  Consumer Tests Summary"
echo "=========================================="
PACT_COUNT=$(ls -1 pacts/*.json 2>/dev/null | wc -l)
echo -e "${GREEN}Generated Pact Files: $PACT_COUNT${NC}"

if [ $PACT_COUNT -gt 0 ]; then
    echo ""
    echo "Pact files:"
    ls -1 pacts/*.json | while read file; do
        echo -e "  ${YELLOW}→${NC} $(basename "$file")"
    done
fi

echo ""
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo -e "${GREEN}✓ Consumer tests completed successfully!${NC}"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo ""
echo "Next steps:"
echo "  1. Review generated pact files in pacts/ directory"
echo "  2. Run provider verification: ./scripts/run-provider-tests.sh"
echo "  3. Publish pacts to broker: ./scripts/publish-pacts.sh"
echo ""
