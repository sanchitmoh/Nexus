#!/bin/bash
# k6 Installation Script
# Installs k6 load testing tool for contract tests

set -e

# Colors
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

log_info() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

detect_os() {
    if [[ "$OSTYPE" == "linux-gnu"* ]]; then
        echo "linux"
    elif [[ "$OSTYPE" == "darwin"* ]]; then
        echo "macos"
    elif [[ "$OSTYPE" == "msys" ]] || [[ "$OSTYPE" == "win32" ]]; then
        echo "windows"
    else
        echo "unknown"
    fi
}

check_existing() {
    if command -v k6 &> /dev/null; then
        local version=$(k6 version)
        log_info "k6 is already installed: $version"
        read -p "Reinstall? (y/N): " -n 1 -r
        echo
        if [[ ! $REPLY =~ ^[Yy]$ ]]; then
            exit 0
        fi
    fi
}

install_macos() {
    log_info "Installing k6 on macOS..."
    
    if command -v brew &> /dev/null; then
        log_info "Using Homebrew..."
        brew install k6
    else
        log_warn "Homebrew not found. Installing manually..."
        
        # Download latest release
        local K6_VERSION="v0.48.0"
        local ARCH=$(uname -m)
        
        if [[ "$ARCH" == "arm64" ]]; then
            local URL="https://github.com/grafana/k6/releases/download/${K6_VERSION}/k6-${K6_VERSION}-macos-arm64.zip"
        else
            local URL="https://github.com/grafana/k6/releases/download/${K6_VERSION}/k6-${K6_VERSION}-macos-amd64.zip"
        fi
        
        log_info "Downloading from $URL..."
        curl -L "$URL" -o /tmp/k6.zip
        
        log_info "Extracting..."
        unzip -o /tmp/k6.zip -d /tmp/
        
        log_info "Installing to /usr/local/bin..."
        sudo mv /tmp/k6-*/k6 /usr/local/bin/
        sudo chmod +x /usr/local/bin/k6
        
        log_info "Cleaning up..."
        rm -rf /tmp/k6.zip /tmp/k6-*
    fi
}

install_linux() {
    log_info "Installing k6 on Linux..."
    
    if command -v apt-get &> /dev/null; then
        log_info "Using APT (Debian/Ubuntu)..."
        
        sudo gpg -k
        sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg \
          --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
        echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" | \
          sudo tee /etc/apt/sources.list.d/k6.list
        sudo apt-get update
        sudo apt-get install k6
        
    elif command -v yum &> /dev/null; then
        log_info "Using YUM (RHEL/CentOS)..."
        
        sudo rpm --import https://dl.k6.io/key.gpg
        sudo tee /etc/yum.repos.d/k6.repo <<EOF
[k6]
name=k6
baseurl=https://dl.k6.io/rpm
enabled=1
gpgcheck=1
gpgkey=https://dl.k6.io/key.gpg
EOF
        sudo yum install k6
        
    else
        log_warn "Package manager not found. Installing manually..."
        
        local K6_VERSION="v0.48.0"
        local ARCH=$(uname -m)
        
        if [[ "$ARCH" == "aarch64" ]]; then
            local URL="https://github.com/grafana/k6/releases/download/${K6_VERSION}/k6-${K6_VERSION}-linux-arm64.tar.gz"
        else
            local URL="https://github.com/grafana/k6/releases/download/${K6_VERSION}/k6-${K6_VERSION}-linux-amd64.tar.gz"
        fi
        
        log_info "Downloading from $URL..."
        curl -L "$URL" -o /tmp/k6.tar.gz
        
        log_info "Extracting..."
        tar -xzf /tmp/k6.tar.gz -C /tmp/
        
        log_info "Installing to /usr/local/bin..."
        sudo mv /tmp/k6-*/k6 /usr/local/bin/
        sudo chmod +x /usr/local/bin/k6
        
        log_info "Cleaning up..."
        rm -rf /tmp/k6.tar.gz /tmp/k6-*
    fi
}

install_windows() {
    log_error "For Windows, please use one of these methods:"
    echo ""
    echo "1. Chocolatey:"
    echo "   choco install k6"
    echo ""
    echo "2. Scoop:"
    echo "   scoop install k6"
    echo ""
    echo "3. Manual download:"
    echo "   https://github.com/grafana/k6/releases/latest"
    echo ""
    exit 1
}

verify_installation() {
    log_info "Verifying installation..."
    
    if command -v k6 &> /dev/null; then
        local version=$(k6 version)
        log_info "✅ k6 installed successfully: $version"
        return 0
    else
        log_error "❌ k6 installation failed"
        return 1
    fi
}

show_usage() {
    log_info "k6 installed! Run contract tests:"
    echo ""
    echo "  cd nexus-platform/k6/contract"
    echo "  k6 run ingest-e2e.js"
    echo ""
    echo "See nexus-platform/k6/README.md for more details."
}

main() {
    echo "=========================================="
    echo "k6 Installation Script"
    echo "=========================================="
    echo ""
    
    check_existing
    
    local OS=$(detect_os)
    log_info "Detected OS: $OS"
    
    case "$OS" in
        macos)
            install_macos
            ;;
        linux)
            install_linux
            ;;
        windows)
            install_windows
            ;;
        *)
            log_error "Unsupported OS: $OSTYPE"
            exit 1
            ;;
    esac
    
    echo ""
    verify_installation
    echo ""
    show_usage
}

main "$@"
