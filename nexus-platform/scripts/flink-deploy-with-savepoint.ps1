# Flink Job Deployment with Savepoint Protocol (PowerShell)
# 
# This script implements the CI savepoint protocol for zero-downtime Flink job deployments.
# It creates a savepoint from the running job, stops it gracefully, then redeploys with 
# state restoration from the savepoint.
#
# Usage:
#   .\flink-deploy-with-savepoint.ps1 -JobClass <class> -JarPath <path> [-JobArgs <args>]
#
# Parameters:
#   -JobClass           Main class of the Flink job
#   -JarPath            Path to the JAR file
#   -JobArgs            Optional job arguments (space-separated string)
#   -FlinkHost          Flink JobManager host (default: localhost)
#   -FlinkPort          Flink JobManager port (default: 8081)
#   -SavepointTimeout   Savepoint creation timeout in seconds (default: 300)
#   -DeploymentTimeout  Job deployment timeout in seconds (default: 120)

param(
    [Parameter(Mandatory=$true)]
    [string]$JobClass,
    
    [Parameter(Mandatory=$true)]
    [string]$JarPath,
    
    [Parameter(Mandatory=$false)]
    [string]$JobArgs = "",
    
    [Parameter(Mandatory=$false)]
    [string]$FlinkHost = "localhost",
    
    [Parameter(Mandatory=$false)]
    [int]$FlinkPort = 8081,
    
    [Parameter(Mandatory=$false)]
    [int]$SavepointTimeout = 300,
    
    [Parameter(Mandatory=$false)]
    [int]$DeploymentTimeout = 120
)

$ErrorActionPreference = "Stop"

function Write-Log {
    param([string]$Message)
    Write-Host "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] $Message"
}

function Write-ErrorLog {
    param([string]$Message)
    Write-Error "[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] ERROR: $Message"
}

$FlinkApi = "http://${FlinkHost}:${FlinkPort}"

Write-Log "=== Flink Deployment with Savepoint Protocol ==="
Write-Log "Job class: $JobClass"
Write-Log "JAR path: $JarPath"
Write-Log "Flink API: $FlinkApi"

# Verify JAR exists
if (-not (Test-Path $JarPath)) {
    Write-ErrorLog "JAR file not found: $JarPath"
    exit 1
}

# Find running job by main class
Write-Log "Finding running job for class: $JobClass"
try {
    $jobsResponse = Invoke-RestMethod -Uri "$FlinkApi/jobs" -Method Get
} catch {
    $jobsResponse = @{ jobs = @() }
}

$runningJobId = $null
foreach ($job in $jobsResponse.jobs) {
    try {
        $jobDetails = Invoke-RestMethod -Uri "$FlinkApi/jobs/$($job.id)/config" -Method Get
        if ($jobDetails.'job-class' -eq $JobClass) {
            if ($runningJobId) {
                Write-ErrorLog "Multiple jobs found for class $JobClass"
                exit 2
            }
            $runningJobId = $job.id
            Write-Log "Found running job: $runningJobId"
        }
    } catch {
        # Ignore errors for individual job queries
    }
}

# If no running job, deploy fresh
if (-not $runningJobId) {
    Write-Log "No running job found for $JobClass - deploying fresh"
    
    # Upload JAR
    Write-Log "Uploading JAR..."
    $jarFile = Get-Item $JarPath
    $boundary = [System.Guid]::NewGuid().ToString()
    $headers = @{
        "Content-Type" = "multipart/form-data; boundary=$boundary"
    }
    
    $bodyLines = @(
        "--$boundary",
        "Content-Disposition: form-data; name=`"jarfile`"; filename=`"$($jarFile.Name)`"",
        "Content-Type: application/octet-stream",
        "",
        [System.IO.File]::ReadAllText($JarPath),
        "--$boundary--"
    )
    $body = $bodyLines -join "`r`n"
    
    try {
        $uploadResponse = Invoke-RestMethod -Uri "$FlinkApi/jars/upload" -Method Post -Headers $headers -Body $body
        $jarId = $uploadResponse.filename -replace '.*/', ''
    } catch {
        Write-ErrorLog "JAR upload failed: $_"
        exit 5
    }
    
    Write-Log "JAR uploaded: $jarId"
    
    # Run job
    Write-Log "Starting job..."
    $runPayload = @{
        entryClass = $JobClass
        programArgs = $JobArgs
    } | ConvertTo-Json
    
    try {
        $runResponse = Invoke-RestMethod -Uri "$FlinkApi/jars/$jarId/run" -Method Post -Body $runPayload -ContentType "application/json"
        $newJobId = $runResponse.jobid
    } catch {
        Write-ErrorLog "Job deployment failed: $_"
        exit 5
    }
    
    Write-Log "Job deployed successfully: $newJobId"
    Write-Log "=== Deployment Complete ==="
    exit 0
}

# Savepoint-based deployment for running job
Write-Log "Creating savepoint for job: $runningJobId"
$savepointPayload = @{
    "cancel-job" = $false
} | ConvertTo-Json

try {
    $savepointTriggerResponse = Invoke-RestMethod -Uri "$FlinkApi/jobs/$runningJobId/savepoints" -Method Post -Body $savepointPayload -ContentType "application/json"
    $savepointTriggerId = $savepointTriggerResponse.'request-id'
} catch {
    Write-ErrorLog "Failed to trigger savepoint: $_"
    exit 3
}

Write-Log "Savepoint triggered: $savepointTriggerId"

# Poll for savepoint completion
$savepointPath = $null
$elapsed = 0
$pollInterval = 2

while ($elapsed -lt $SavepointTimeout) {
    try {
        $savepointStatusResponse = Invoke-RestMethod -Uri "$FlinkApi/jobs/$runningJobId/savepoints/$savepointTriggerId" -Method Get
        $status = $savepointStatusResponse.status.id
        
        switch ($status) {
            "COMPLETED" {
                $savepointPath = $savepointStatusResponse.operation.location
                Write-Log "Savepoint created: $savepointPath"
                break
            }
            "IN_PROGRESS" {
                Write-Log "Savepoint in progress... ($elapsed s / $SavepointTimeout s)"
                Start-Sleep -Seconds $pollInterval
                $elapsed += $pollInterval
            }
            "FAILED" {
                Write-ErrorLog "Savepoint creation failed"
                exit 3
            }
            default {
                Write-Log "Unknown savepoint status: $status"
                Start-Sleep -Seconds $pollInterval
                $elapsed += $pollInterval
            }
        }
        
        if ($savepointPath) { break }
    } catch {
        Start-Sleep -Seconds $pollInterval
        $elapsed += $pollInterval
    }
}

if (-not $savepointPath) {
    Write-ErrorLog "Savepoint creation timed out after $SavepointTimeout seconds"
    exit 3
}

# Cancel job
Write-Log "Canceling job: $runningJobId"
try {
    Invoke-RestMethod -Uri "$FlinkApi/jobs/${runningJobId}?mode=cancel" -Method Patch
} catch {
    Write-ErrorLog "Job cancellation failed: $_"
    exit 4
}

# Wait for job to be canceled
$elapsed = 0
while ($elapsed -lt 60) {
    try {
        $jobStatus = (Invoke-RestMethod -Uri "$FlinkApi/jobs/$runningJobId" -Method Get).state
        if ($jobStatus -in @("CANCELED", "FAILED", "")) {
            Write-Log "Job canceled: $runningJobId"
            break
        }
    } catch {
        Write-Log "Job no longer exists"
        break
    }
    
    Write-Log "Waiting for job cancellation... ($elapsed s / 60s)"
    Start-Sleep -Seconds 2
    $elapsed += 2
}

# Upload new JAR (reusing upload code from above)
Write-Log "Uploading new JAR..."
$jarFile = Get-Item $JarPath
$boundary = [System.Guid]::NewGuid().ToString()
$headers = @{
    "Content-Type" = "multipart/form-data; boundary=$boundary"
}

$bodyLines = @(
    "--$boundary",
    "Content-Disposition: form-data; name=`"jarfile`"; filename=`"$($jarFile.Name)`"",
    "Content-Type: application/octet-stream",
    "",
    [System.IO.File]::ReadAllText($JarPath),
    "--$boundary--"
)
$body = $bodyLines -join "`r`n"

try {
    $uploadResponse = Invoke-RestMethod -Uri "$FlinkApi/jars/upload" -Method Post -Headers $headers -Body $body
    $jarId = $uploadResponse.filename -replace '.*/', ''
} catch {
    Write-ErrorLog "JAR upload failed: $_"
    exit 5
}

Write-Log "JAR uploaded: $jarId"

# Deploy job with savepoint restoration
Write-Log "Deploying job with savepoint restoration..."
$runPayload = @{
    entryClass = $JobClass
    programArgs = $JobArgs
    savepointPath = $savepointPath
    allowNonRestoredState = $false
} | ConvertTo-Json

try {
    $runResponse = Invoke-RestMethod -Uri "$FlinkApi/jars/$jarId/run" -Method Post -Body $runPayload -ContentType "application/json"
    $newJobId = $runResponse.jobid
} catch {
    Write-ErrorLog "Job deployment failed: $_"
    exit 5
}

Write-Log "Job deployed successfully: $newJobId"

# Wait for job to reach RUNNING state
Write-Log "Waiting for job to start..."
$elapsed = 0
while ($elapsed -lt $DeploymentTimeout) {
    try {
        $jobStatus = (Invoke-RestMethod -Uri "$FlinkApi/jobs/$newJobId" -Method Get).state
        
        switch ($jobStatus) {
            "RUNNING" {
                Write-Log "Job is running: $newJobId"
                Write-Log "=== Deployment Complete ==="
                exit 0
            }
            { $_ -in @("FAILED", "CANCELED") } {
                Write-ErrorLog "Job entered terminal state: $jobStatus"
                exit 6
            }
            default {
                Write-Log "Job status: $jobStatus ($elapsed s / $DeploymentTimeout s)"
                Start-Sleep -Seconds 2
                $elapsed += 2
            }
        }
    } catch {
        Start-Sleep -Seconds 2
        $elapsed += 2
    }
}

Write-ErrorLog "Job deployment health check timed out after $DeploymentTimeout seconds"
exit 6
