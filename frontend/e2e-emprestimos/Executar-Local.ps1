[CmdletBinding()]
param(
    [ValidateRange(0, 65535)][int]$DatabasePort = 0,
    [ValidateRange(1, 65535)][int]$BackendPort = 8089,
    [ValidateRange(1, 65535)][int]$FrontendPort = 5189
)

$ErrorActionPreference = 'Stop'
$frontend = Split-Path -Parent $PSScriptRoot
$backend = Join-Path (Split-Path -Parent $frontend) 'backend'
$jar = @(Get-ChildItem -LiteralPath "$backend/target" -Filter 'picsou-backend-*.jar' -File -ErrorAction SilentlyContinue)
if ($jar.Count -ne 1) { throw 'Execute mvn verify no backend para produzir um JAR Spring Boot.' }
$playwright = Join-Path $frontend 'node_modules/@playwright/test/cli.js'
if (!(Test-Path "$frontend/node_modules/vite/bin/vite.js") -or !(Test-Path $playwright)) {
    throw 'Instale as dependências do frontend antes de executar os E2E.'
}
& docker info --format '{{.ServerVersion}}' | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'O Docker Desktop precisa estar acessível neste PowerShell.' }
$requestedPorts = @($DatabasePort, $BackendPort, $FrontendPort) | Where-Object { $_ -ne 0 }
if (@($requestedPorts | Group-Object | Where-Object Count -gt 1).Count) {
    throw 'Use portas diferentes para o banco, o backend e o frontend.'
}
foreach ($port in $requestedPorts) {
    $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
    try {
        $listener.Start()
    } catch {
        throw "Não foi possível abrir 127.0.0.1:${port}. Use outra porta. $($_.Exception.GetBaseException().Message)"
    } finally { $listener.Stop() }
}

$runId = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 8)
$output = Join-Path $frontend "test-results/entrega2-$runId"
New-Item -ItemType Directory -Path $output -Force | Out-Null
Write-Host "Evidências do E2E: $output"

$dbPassword = [Guid]::NewGuid().ToString('N')
$encryptionBytes = New-Object byte[] 32
$random = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $random.GetBytes($encryptionBytes) } finally { $random.Dispose() }
$backendUrl = "http://127.0.0.1:$BackendPort"
$frontendUrl = "https://127.0.0.1:$FrontendPort"
$processes = @()
$containerId = $null
$result = 1
$variables = @{
    SPRING_DATASOURCE_USERNAME = 'picsou_e2e'
    SPRING_DATASOURCE_PASSWORD = $dbPassword
    JWT_SECRET = [Guid]::NewGuid().ToString('N') + [Guid]::NewGuid().ToString('N')
    CRYPTO_ENCRYPTION_KEY = [Convert]::ToBase64String($encryptionBytes)
    APP_USERNAME = ''
    APP_PASSWORD_HASH = ''
    ALLOWED_ORIGINS = $frontendUrl
    SECURE_COOKIES = 'true'
    MCP_ENABLED = 'false'
    VITE_DEMO_MODE = 'false'
    VITE_API_TARGET = $backendUrl
    E2E_BASE_URL = $frontendUrl
    E2E_USERNAME = 'entrega2_e2e'
    E2E_PASSWORD = [Guid]::NewGuid().ToString('N')
    ENTREGA2_LOCAL_TLS = '1'
    ENTREGA2_OUTPUT_DIR = $output
}
$previous = @{}

function Wait-Ready([string]$label, [scriptblock]$probe) {
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        if (& $probe) { return }
        Start-Sleep -Seconds 2
    }
    throw "$label não respondeu. Consulte os logs em $output."
}

function Start-TestProcess([string]$program, [string[]]$arguments, [string]$directory, [string]$logName) {
    $start = @{
        FilePath = $program; ArgumentList = $arguments; WorkingDirectory = $directory
        WindowStyle = 'Hidden'; PassThru = $true
        RedirectStandardOutput = "$output/$logName.log"
        RedirectStandardError = "$output/$logName-stderr.log"
    }
    Start-Process @start
}

try {
    $dbPublish = if ($DatabasePort -eq 0) { '127.0.0.1::5432' } else { "127.0.0.1:${DatabasePort}:5432" }
    $dockerArgs = @('run', '-d', '--rm', '--name', "picsou-e2e-$runId",
        '-p', $dbPublish, '-e', 'POSTGRES_DB=picsou_e2e',
        '-e', 'POSTGRES_USER=picsou_e2e', '-e', "POSTGRES_PASSWORD=$dbPassword", 'postgres:16-alpine')
    $containerId = & docker @dockerArgs
    if ($LASTEXITCODE -ne 0 -or !$containerId) { throw 'Falha ao iniciar o PostgreSQL descartável.' }
    $binding = & docker port $containerId '5432/tcp'
    if ($LASTEXITCODE -ne 0 -or "$binding" -notmatch '^127\.0\.0\.1:([1-9][0-9]*)$') {
        throw 'O Docker não informou a porta local do PostgreSQL.'
    }
    $publishedDatabasePort = $Matches[1]
    $variables['SPRING_DATASOURCE_URL'] = "jdbc:postgresql://127.0.0.1:${publishedDatabasePort}/picsou_e2e"
    Write-Host "PostgreSQL descartável em 127.0.0.1:$publishedDatabasePort"
    Wait-Ready 'PostgreSQL' {
        & docker exec $containerId pg_isready -h 127.0.0.1 -U picsou_e2e -d picsou_e2e -q
        return $LASTEXITCODE -eq 0
    }

    foreach ($name in $variables.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $variables[$name], 'Process')
    }
    $backendProcess = Start-TestProcess 'java' @(
        '-jar', ('"' + $jar[0].FullName + '"'), '--server.address=127.0.0.1', "--server.port=$BackendPort"
    ) $backend 'backend'
    $processes += $backendProcess
    Wait-Ready 'Backend' {
        if ($backendProcess.HasExited) { throw "O backend encerrou. Consulte $output/backend.log." }
        try {
            $status = Invoke-RestMethod "$backendUrl/api/setup/status" -TimeoutSec 2
            return $status.state -eq 'PENDING_ADMIN'
        } catch { return $false }
    }

    $admin = @{username = $env:E2E_USERNAME; password = $env:E2E_PASSWORD} | ConvertTo-Json
    $security = @{allowedOrigins = @($frontendUrl); secureCookies = $true} | ConvertTo-Json
    Invoke-RestMethod "$backendUrl/api/setup/admin" -Method Post -ContentType 'application/json' -Body $admin | Out-Null
    Invoke-RestMethod "$backendUrl/api/setup/security" -Method Post -ContentType 'application/json' -Body $security | Out-Null
    Invoke-RestMethod "$backendUrl/api/setup/complete" -Method Post | Out-Null

    $frontendProcess = Start-TestProcess 'node' @(
        'node_modules/vite/bin/vite.js', '--host', '127.0.0.1', '--port', $FrontendPort, '--strictPort'
    ) $frontend 'frontend'
    $processes += $frontendProcess
    Wait-Ready 'Frontend e proxy do backend' {
        if ($frontendProcess.HasExited) { throw "O frontend encerrou. Consulte $output/frontend-stderr.log." }
        $ready = & curl.exe --insecure --fail --silent --max-time 2 "$frontendUrl/api/setup/status"
        return $LASTEXITCODE -eq 0 -and ($ready | ConvertFrom-Json).state -eq 'COMPLETE'
    }

    Push-Location $frontend
    try {
        & node $playwright test '--config=e2e-emprestimos/playwright.config.ts'
        $result = $LASTEXITCODE
    } finally { Pop-Location }
} finally {
    foreach ($process in $processes) {
        if (!$process.HasExited) { Stop-Process -Id $process.Id -ErrorAction SilentlyContinue }
    }
    if ($containerId -and $containerId -match '^[a-f0-9]{64}$') {
        & docker stop $containerId | Out-Null
    }
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
}
exit $result
