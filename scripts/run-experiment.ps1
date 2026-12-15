param(
    [ValidateSet("pilot","calibration","test")]
    [string]$Stage = "pilot",

    [int]$Repetitions = 1,

    [int]$DeadlineMs = 60000,

    [int]$Seed = 42
)

$ErrorActionPreference = "Stop"

Set-Location (Split-Path $PSScriptRoot -Parent)

foreach ($tool in @("java","mvn","ollama")) {
    if (!(Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "Missing dependency: $tool"
    }
}

$dataset = "datasets/$Stage.json"

if (!(Test-Path $dataset)) {
    throw "Dataset missing: $dataset"
}

$env:MAVEN_OPTS = "-Xms64m -Xmx512m"

mvn test

if ($LASTEXITCODE -ne 0) {
    throw "Java validation failed"
}

$ram = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1024

Write-Host "Available RAM: $([math]::Round($ram)) MiB"

if ($ram -lt 1024) {
    throw "CRITICAL MEMORY: Experiment not started"
}

$models = ollama list | Out-String

if ($LASTEXITCODE -ne 0) {
    throw "Ollama unavailable"
}

if ($models -notmatch "llama3\.2:1b") {
    throw "Required model missing: llama3.2:1b"
}

Write-Host "Starting $Stage experiment"

mvn exec:java `
    "-Dexec.mainClass=io.jvmdebate.benchmark.BenchmarkCli" `
    "-Dexec.args=$dataset $Repetitions $DeadlineMs $Seed"

if ($LASTEXITCODE -ne 0) {
    throw "Benchmark execution failed"
}

Write-Host "Check benchmark output for completion status"