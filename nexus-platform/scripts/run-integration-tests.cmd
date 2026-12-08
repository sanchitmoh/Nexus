@echo off
REM Integration Test Execution Script for Windows
REM Runs all integration tests with proper logging and error handling

setlocal enabledelayedexpansion

REM Configuration
set SCRIPT_DIR=%~dp0
set PROJECT_ROOT=%SCRIPT_DIR%..
set LOG_DIR=%PROJECT_ROOT%\target\test-logs
set TIMESTAMP=%date:~-4,4%%date:~-10,2%%date:~-7,2%_%time:~0,2%%time:~3,2%%time:~6,2%
set TIMESTAMP=%TIMESTAMP: =0%

REM Functions (via labels)
goto :main

:log_info
    echo [INFO] %~1
    exit /b 0

:log_success
    echo [SUCCESS] %~1
    exit /b 0

:log_warning
    echo [WARNING] %~1
    exit /b 0

:log_error
    echo [ERROR] %~1
    exit /b 0

:check_docker
    docker ps >nul 2>&1
    if errorlevel 1 (
        call :log_error "Docker is not running. Please start Docker Desktop."
        exit /b 1
    )
    call :log_success "Docker is running"
    exit /b 0

:check_maven
    where mvn >nul 2>&1
    if errorlevel 1 (
        call :log_error "Maven is not installed. Please install Maven first."
        exit /b 1
    )
    call :log_success "Maven is available"
    exit /b 0

:create_log_dir
    if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"
    call :log_info "Logs will be saved to: %LOG_DIR%"
    exit /b 0

:cleanup_containers
    call :log_info "Cleaning up old containers..."
    docker container prune -f >nul 2>&1
    call :log_success "Container cleanup complete"
    exit /b 0

:run_all_tests
    call :log_info "Running all integration tests..."
    cd /d "%PROJECT_ROOT%"
    
    mvn verify -DskipUTs=true > "%LOG_DIR%\all_tests_%TIMESTAMP%.log" 2>&1
    if errorlevel 1 (
        call :log_error "Some integration tests failed"
        exit /b 1
    )
    
    call :log_success "All integration tests passed"
    exit /b 0

:run_service_tests
    set SERVICE=%~1
    set SERVICE_PATH=%PROJECT_ROOT%\services\%SERVICE%
    
    if not exist "%SERVICE_PATH%" (
        call :log_warning "Service not found: %SERVICE%"
        exit /b 1
    )
    
    call :log_info "Running integration tests for: %SERVICE%"
    cd /d "%SERVICE_PATH%"
    
    mvn verify -DskipUTs=true > "%LOG_DIR%\%SERVICE%_%TIMESTAMP%.log" 2>&1
    if errorlevel 1 (
        call :log_error "%SERVICE%: Tests failed"
        exit /b 1
    )
    
    call :log_success "%SERVICE%: All tests passed"
    exit /b 0

:generate_report
    call :log_info "Generating test report..."
    
    set TOTAL_TESTS=0
    set FAILED_TESTS=0
    set PASSED_TESTS=0
    
    REM Count test results (simplified for Windows)
    for /r "%PROJECT_ROOT%\services" %%f in (target\failsafe-reports\TEST-*.xml) do (
        if exist "%%f" (
            REM Simple count - actual parsing would require more complex script
            set /a TOTAL_TESTS+=1
        )
    )
    
    echo.
    echo ==========================================
    echo Integration Test Summary
    echo ==========================================
    echo Total Test Files: %TOTAL_TESTS%
    echo See logs in: %LOG_DIR%
    echo ==========================================
    echo.
    
    exit /b 0

:show_usage
    echo Usage: %~nx0 [OPTIONS] [SERVICE]
    echo.
    echo Run integration tests for NexusObserver platform
    echo.
    echo OPTIONS:
    echo     -a, --all           Run all integration tests (default)
    echo     -s, --service       Run tests for specific service
    echo     -c, --clean         Clean up Docker containers before running
    echo     -h, --help          Show this help message
    echo.
    echo SERVICES:
    echo     ingestion-gateway
    echo     alert-engine
    echo     clickhouse-writer
    echo     audit-service
    echo     query-api
    echo     graph-service
    echo     stream-processor
    echo     notification-service
    echo.
    echo EXAMPLES:
    echo     %~nx0 --all
    echo     %~nx0 --service ingestion-gateway
    echo     %~nx0 --clean --all
    echo.
    exit /b 0

:main
    set RUN_MODE=all
    set SERVICE=
    set DO_CLEANUP=0
    
    REM Parse arguments
    :parse_args
    if "%~1"=="" goto :after_parse
    if /i "%~1"=="-a" set RUN_MODE=all& shift & goto :parse_args
    if /i "%~1"=="--all" set RUN_MODE=all& shift & goto :parse_args
    if /i "%~1"=="-s" set RUN_MODE=service& set SERVICE=%~2& shift & shift & goto :parse_args
    if /i "%~1"=="--service" set RUN_MODE=service& set SERVICE=%~2& shift & shift & goto :parse_args
    if /i "%~1"=="-c" set DO_CLEANUP=1& shift & goto :parse_args
    if /i "%~1"=="--clean" set DO_CLEANUP=1& shift & goto :parse_args
    if /i "%~1"=="-h" call :show_usage & exit /b 0
    if /i "%~1"=="--help" call :show_usage & exit /b 0
    
    call :log_error "Unknown option: %~1"
    call :show_usage
    exit /b 1
    
    :after_parse
    
    REM Header
    echo.
    echo ==========================================
    echo NexusObserver Integration Test Runner
    echo ==========================================
    echo.
    
    REM Pre-flight checks
    call :log_info "Running pre-flight checks..."
    call :check_docker || exit /b 1
    call :check_maven || exit /b 1
    
    if %DO_CLEANUP%==1 call :cleanup_containers
    
    call :create_log_dir
    
    REM Run tests
    set EXIT_CODE=0
    
    if "%RUN_MODE%"=="all" (
        call :run_all_tests || set EXIT_CODE=1
    ) else if "%RUN_MODE%"=="service" (
        call :run_service_tests "%SERVICE%" || set EXIT_CODE=1
    )
    
    REM Generate report
    call :generate_report
    
    REM Show log location
    echo.
    call :log_info "Test logs saved to: %LOG_DIR%"
    
    exit /b %EXIT_CODE%
