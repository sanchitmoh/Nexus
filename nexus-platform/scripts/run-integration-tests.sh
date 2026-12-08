#!/bin/bash
# Integration Test Execution Script
# Runs all integration tests with proper logging and error handling

set -e  # Exit on error

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# Configuration
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
LOG_DIR="${PROJECT_ROOT}/target/test-logs"
TIMESTAMP=$(date +%Y%m%d_%H%M%S)

# Functions
log_info() {
    echo -e "${BLUE}[INFO]${NC} $1"
}

log_success() {
    echo -e "${GREEN}[SUCCESS]${NC} $1"
}

log_warning() {
    echo -e "${YELLOW}[WARNING]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

check_docker() {
    if ! command -v docker &> /dev/null; then
        log_error "Docker is not installed. Please install Docker first."
        exit 1
    fi

    if ! docker ps &> /dev/null; then
        log_error "Docker daemon is not running. Please start Docker."
        exit 1
    fi

    log_success "Docker is running"
}

check_maven() {
    if ! command -v mvn &> /dev/null; then
        log_error "Maven is not installed. Please install Maven first."
        exit 1
    fi

    log_success "Maven is available: $(mvn --version | head -n 1)"
}

cleanup_containers() {
    log_info "Cleaning up old containers..."
    docker container prune -f > /dev/null 2>&1 || true
    log_success "Container cleanup complete"
}

create_log_dir() {
    mkdir -p "${LOG_DIR}"
    log_info "Logs will be saved to: ${LOG_DIR}"
}

run_service_tests() {
    local service=$1
    local service_path="${PROJECT_ROOT}/services/${service}"
    
    if [ ! -d "${service_path}" ]; then
        log_warning "Service not found: ${service}"
        return 1
    fi

    log_info "Running integration tests for: ${service}"
    
    cd "${service_path}"
    
    if mvn verify -DskipUTs=true 2>&1 | tee "${LOG_DIR}/${service}_${TIMESTAMP}.log"; then
        log_success "${service}: All tests passed ✓"
        return 0
    else
        log_error "${service}: Tests failed ✗"
        return 1
    fi
}

run_all_tests() {
    log_info "Running all integration tests..."
    
    cd "${PROJECT_ROOT}"
    
    if mvn verify -DskipUTs=true 2>&1 | tee "${LOG_DIR}/all_tests_${TIMESTAMP}.log"; then
        log_success "All integration tests passed ✓"
        return 0
    else
        log_error "Some integration tests failed ✗"
        return 1
    fi
}

generate_report() {
    log_info "Generating test report..."
    
    local total_tests=0
    local failed_tests=0
    local passed_tests=0
    
    # Count test results from failsafe reports
    for report in "${PROJECT_ROOT}"/services/*/target/failsafe-reports/TEST-*.xml; do
        if [ -f "$report" ]; then
            local tests=$(grep -oP 'tests="\K[0-9]+' "$report" || echo 0)
            local failures=$(grep -oP 'failures="\K[0-9]+' "$report" || echo 0)
            total_tests=$((total_tests + tests))
            failed_tests=$((failed_tests + failures))
        fi
    done
    
    passed_tests=$((total_tests - failed_tests))
    
    echo ""
    echo "=========================================="
    echo "Integration Test Summary"
    echo "=========================================="
    echo "Total Tests:   ${total_tests}"
    echo "Passed:        ${GREEN}${passed_tests}${NC}"
    echo "Failed:        ${RED}${failed_tests}${NC}"
    echo "Success Rate:  $(awk "BEGIN {printf \"%.1f%%\", (${passed_tests}/${total_tests})*100}")"
    echo "=========================================="
    echo ""
    
    if [ ${failed_tests} -eq 0 ]; then
        log_success "All integration tests passed! 🎉"
        return 0
    else
        log_error "${failed_tests} test(s) failed"
        return 1
    fi
}

show_usage() {
    cat << EOF
Usage: $0 [OPTIONS] [SERVICE]

Run integration tests for NexusObserver platform

OPTIONS:
    -a, --all           Run all integration tests (default)
    -s, --service       Run tests for specific service
    -c, --clean         Clean up Docker containers before running
    -h, --help          Show this help message

SERVICES:
    ingestion-gateway
    alert-engine
    clickhouse-writer
    audit-service
    query-api
    graph-service
    stream-processor
    notification-service

EXAMPLES:
    # Run all tests
    $0 --all

    # Run tests for specific service
    $0 --service ingestion-gateway

    # Clean and run all tests
    $0 --clean --all

EOF
}

# Main execution
main() {
    local run_mode="all"
    local service=""
    local do_cleanup=false
    
    # Parse arguments
    while [[ $# -gt 0 ]]; do
        case $1 in
            -a|--all)
                run_mode="all"
                shift
                ;;
            -s|--service)
                run_mode="service"
                service="$2"
                shift 2
                ;;
            -c|--clean)
                do_cleanup=true
                shift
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
    
    # Header
    echo ""
    echo "=========================================="
    echo "NexusObserver Integration Test Runner"
    echo "=========================================="
    echo ""
    
    # Pre-flight checks
    log_info "Running pre-flight checks..."
    check_docker
    check_maven
    
    if [ "$do_cleanup" = true ]; then
        cleanup_containers
    fi
    
    create_log_dir
    
    # Run tests
    local exit_code=0
    
    if [ "$run_mode" = "all" ]; then
        run_all_tests || exit_code=$?
    elif [ "$run_mode" = "service" ]; then
        run_service_tests "$service" || exit_code=$?
    fi
    
    # Generate report
    generate_report || exit_code=$?
    
    # Show log location
    echo ""
    log_info "Test logs saved to: ${LOG_DIR}"
    
    exit $exit_code
}

main "$@"
