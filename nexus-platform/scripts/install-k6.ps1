# k6 Installation Script for Windows
# Installs k6 load testing tool for contract tests

$ErrorActionPreference = "Stop"

function Write-Info {
    param([string]$Message)
    Write-Host "[INFO] $Message" -ForegroundColor Green
}

function Write-Warn {
    param([string]$Message)
    Write-Host "[WARN] $Message" -ForegroundColor Yellow
}

function Write-Error {
    param([string]$Message)
    Write-Host "[ERROR] $Message" -ForegroundColor Red
}

function Test-K6Installed {
    try {
        $version = & k6 version 2>$null
        Write-Info "k6 is already installed: $version"
        
        $response = Read-Host "Reinstall? (y/N)"
        if ($response -ne 'y' -and $response -ne 'Y') {
            exit 0
        }
        return $true
    }
    catch {
        return $false
    }
}

function Install-Chocolatey {
    if (Get-Command choco -ErrorAction SilentlyContinue) {
        Write-Info "Chocolatey is already installed"
        return $true
    }
    
    Write-Info "Installing Chocolatey..."
    try {
        Set-ExecutionPolicy Bypass -Scope Process -Force
        [System.Net.ServicePointManager]::SecurityProtocol = [System.Net.ServicePointManager]::SecurityProtocol -bor 3072
        Invoke-Expression ((New-Object System.Net.WebClient).DownloadString('https://community.chocolatey.org/install.ps1'))
        return $true
    }
    catch {
        Write-Warn "Failed to install Chocolatey: $_"
        return $false
    }
}

function Install-WithChocolatey {
    Write-Info "Installing k6 with Chocolatey..."
    
    if (Install-Chocolatey) {
        choco install k6 -y
        return $true
    }
    
    return $false
}

function Install-WithScoop {
    if (Get-Command scoop -ErrorAction SilentlyContinue) {
        Write-Info "Installing k6 with Scoop..."
        scoop install k6
        return $true
    }
    
    Write-Warn "Scoop not found"
    return $false
}

function Install-Manual {
    Write-Info "Installing k6 manually..."
    
    $K6_VERSION = "v0.48.0"
    $URL = "https://github.com/grafana/k6/releases/download/$K6_VERSION/k6-$K6_VERSION-windows-amd64.zip"
    $TempZip = "$env:TEMP\k6.zip"
    $TempExtract = "$env:TEMP\k6-extract"
    $InstallPath = "$env:ProgramFiles\k6"
    
    try {
        Write-Info "Downloading from $URL..."
        Invoke-WebRequest -Uri $URL -OutFile $TempZip
        
        Write-Info "Extracting..."
        Expand-Archive -Path $TempZip -DestinationPath $TempExtract -Force
        
        Write-Info "Installing to $InstallPath..."
        if (-not (Test-Path $InstallPath)) {
            New-Item -ItemType Directory -Path $InstallPath -Force | Out-Null
        }
        
        Copy-Item "$TempExtract\k6-*\k6.exe" -Destination "$InstallPath\k6.exe" -Force
        
        # Add to PATH
        $currentPath = [Environment]::GetEnvironmentVariable("Path", "Machine")
        if ($currentPath -notlike "*$InstallPath*") {
            Write-Info "Adding to system PATH..."
            [Environment]::SetEnvironmentVariable("Path", "$currentPath;$InstallPath", "Machine")
            $env:Path = "$env:Path;$InstallPath"
        }
        
        Write-Info "Cleaning up..."
        Remove-Item $TempZip -Force -ErrorAction SilentlyContinue
        Remove-Item $TempExtract -Recurse -Force -ErrorAction SilentlyContinue
        
        return $true
    }
    catch {
        Write-Error "Manual installation failed: $_"
        return $false
    }
}

function Test-Installation {
    Write-Info "Verifying installation..."
    
    try {
        $version = & k6 version 2>$null
        Write-Info "✅ k6 installed successfully: $version"
        return $true
    }
    catch {
        Write-Error "❌ k6 installation failed"
        return $false
    }
}

function Show-Usage {
    Write-Info "k6 installed! Run contract tests:"
    Write-Host ""
    Write-Host "  cd nexus-platform\k6\contract"
    Write-Host "  k6 run ingest-e2e.js"
    Write-Host ""
    Write-Host "See nexus-platform\k6\README.md for more details."
}

function Main {
    Write-Host "=========================================="
    Write-Host "k6 Installation Script (Windows)"
    Write-Host "=========================================="
    Write-Host ""
    
    Test-K6Installed
    
    Write-Info "Attempting installation..."
    
    $installed = $false
    
    # Try Chocolatey first
    if (Install-WithChocolatey) {
        $installed = $true
    }
    # Try Scoop
    elseif (Install-WithScoop) {
        $installed = $true
    }
    # Manual installation
    elseif (Install-Manual) {
        $installed = $true
    }
    else {
        Write-Error "All installation methods failed"
        Write-Host ""
        Write-Host "Please try manual installation:"
        Write-Host "  1. Download: https://github.com/grafana/k6/releases/latest"
        Write-Host "  2. Extract k6.exe"
        Write-Host "  3. Add to PATH"
        exit 1
    }
    
    Write-Host ""
    if (Test-Installation) {
        Write-Host ""
        Show-Usage
    }
}

Main
