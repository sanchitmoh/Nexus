#!/bin/bash
# k6 Contract Test Runner
# Runs all contract tests and generates report

set -e

GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONTRACT_DIR="${SCRIPT_DIR}/contract"
RESULTS_DIR="${SCRIPT_DIR}/results"

log_info() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

check_k6() {
    if ! command -v k6 &> /dev/null; then
        log_error "k6 is not installed"
        log_info "Run: ./scripts/install-k6.sh"
        exit 1
    fi
    
    log_info "k6 version: $(k6 version)"
}

check_services() {
    log_info "Checking required services..."
    
    # Check ingestion-gateway
    if ! curl -s http://localhost:8080/actuator/health > /dev/null 2>&1; then
        log_warn "Ingestion gateway not responding at http://localhost:8080"
        log_warn "Start with: cd services/ingestion-gateway && mvn spring-boot:run"
    fi
    
    # Check ClickHouse
    if ! curl -s http://localhost:8123/ping > /dev/null 2>&1; then
        log_warn "ClickHouse not responding at http://localhost:8123"
        log_warn "Start with: docker-compose -f docker-compose.base.yml up -d clickhouse"
    fi
}

create_results_dir() {
    mkdir -p "${RESULTS_DIR}"
    log_info "Results will be saved to: ${RESULTS_DIR}"
}

run_test() {
    local test_file=$1
    local test_name=$(basename "$test_file" .js)
    local result_file="${RESULTS_DIR}/${test_name}_$(date +%Y%m%d_%H%M%S).json"
    
    log_info "Running: $test_name"
    
    cd "${CONTRACT_DIR}"
    
    if k6 run --out json="$result_file" \
         -e INGESTION_GATEWAY_ADDR="${INGESTION_GATEWAY_ADDR:-localhost:4317}" \
         -e CLICKHOUSE_HTTP_URL="${CLICKHOUSE_HTTP_URL:-http://localhost:8123}" \
         "$test_file"; then
        log_info "✅ $test_name PASSED"
        return 0
    else
        log_error "❌ $test_name FAILED"
        return 1
    fi
}

run_all_tests() {
    local passed=0
    local failed=0
    local total=0
    
    log_info "Running all contract tests..."
    echo ""
    
    for test_file in "${CONTRACT_DIR}"/*.js; do
        total=$((total + 1))
        
        if run_test "$test_file"; then
            passed=$((passed + 1))
        else
            failed=$((failed + 1))
        fi
        
        echo ""
    done
    
    # Summary
    echo "=========================================="
    echo "Contract Test Summary"
    echo "=========================================="
    echo "Total Tests:   $total"
    echo -e "Passed:        ${GREEN}$passed${NC}"
    echo -e "Failed:        ${RED}$failed${NC}"
    echo "Success Rate:  $(awk "BEGIN {printf \"%.1f%%\", ($passed/$total)*100}")"
    echo "=========================================="
    echo ""
    
    if [ $failed -eq 0 ]; then
        log_info "All contract tests passed! 🎉"
        return 0
    else
        log_error "$failed test(s) failed"
        return 1
    fi
}

show_usage() {
    cat << EOF
Usage: $0 [OPTIONS] [TEST]

Run k6 contract tests for NexusObserver

OPTIONS:
    -a, --all           Run all contract tests (default)
    -t, --test          Run specific test
    -h, --help          Show this help message

EXAMPLES:
    # Run all tests
    $0 --all

    # Run specific test
    $0 --test ingest-e2e.js

    # With custom endpoints
    INGESTION_GATEWAY_ADDR=localhost:4317 \\
    CLICKHOUSE_HTTP_URL=http://localhost:8123 \\
    $0 --all

EOF
}

main() {
    local run_mode="all"
    local test_file=""
    
    # Parse arguments
    while [[ $# -gt 0 ]]; do
        case $1 in
            -a|--all)
                run_mode="all"
                shift
                ;;
            -t|--test)
                run_mode="single"
                test_file="$2"
                shift 2
                ;;
            -h|--help)
                show_usage
                exit 0
                ;;
            *)
                log_error "Unknown option: $1"
                show_usage
                exit 1
                ;;
        esac
    done
    
    echo "=========================================="
    echo "k6 Contract Test Runner"
    echo "=========================================="
    echo ""
    
    check_k6
    check_services
    create_results_dir
    
    echo ""
    
    local exit_code=0
    
    if [ "$run_mode" = "all" ]; then
        run_all_tests || exit_code=$?
    elif [ "$run_mode" = "single" ]; then
        run_test "${CONTRACT_DIR}/${test_file}" || exit_code=$?
    fi
    
    log_info "Results saved to: ${RESULTS_DIR}"
    
    exit $exit_code
}

main "$@"
