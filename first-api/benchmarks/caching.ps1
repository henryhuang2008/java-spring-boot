param(
    [int]$WarmupSeconds = 8,
    [int]$MeasurementSeconds = 12,
    [int[]]$Concurrency = @(8, 64),
    [int]$ApiPort = 18087,
    [int]$DatabasePort = 15442,
    [int]$RedisPort = 16379
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$jar = Join-Path $root 'target/expense-tracker-0.0.1-SNAPSHOT.jar'
if (-not (Test-Path -LiteralPath $jar)) {
    throw 'Build the executable JAR with the Maven Wrapper before benchmarking.'
}
if ($WarmupSeconds -lt 1 -or $MeasurementSeconds -lt 1 -or ($Concurrency | Where-Object { $_ -lt 1 })) {
    throw 'All measurement durations and concurrency levels must be positive.'
}

$classes = Join-Path $PSScriptRoot 'target'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
& javac -d $classes (Join-Path $PSScriptRoot 'HttpLoadBenchmark.java')
if ($LASTEXITCODE -ne 0) { throw 'Load generator compilation failed.' }

$project = 'expense-tracker-benchmark-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$temporary = Join-Path $env:TEMP $project
New-Item -ItemType Directory -Path $temporary | Out-Null
$envFile = Join-Path $temporary '.env'
$compose = Join-Path $root 'docker-compose.yml'
$resultFolder = Join-Path $PSScriptRoot 'results'
New-Item -ItemType Directory -Path $resultFolder -Force | Out-Null
$resultFile = Join-Path $resultFolder ('caching-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss') + '.csv')

$settings = @{
    DB_HOST = 'localhost'
    DB_PORT = "$DatabasePort"
    REDIS_PORT = "$RedisPort"
    REDIS_HOST = 'localhost'
    CACHE_ENABLED = 'false'
    CACHE_TTL = '5m'
    DB_NAME = 'expense_benchmark'
    DB_USER = 'benchmark_user'
    DB_PASSWORD = [Convert]::ToHexString([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(24))
    API_PORT = "$ApiPort"
    JWT_SECRET = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
    JWT_ISSUER = 'expense-benchmark'
    JWT_AUDIENCE = 'expense-benchmark-api'
    JWT_LIFETIME = '1h'
    VIRTUAL_THREADS_ENABLED = 'false'
    SPRING_PROFILES_ACTIVE = 'production'
    SERVER_ADDRESS = '127.0.0.1'
    SPRING_JPA_SHOW_SQL = 'false'
    SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE = '10'
    SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE = '10'
    SERVER_TOMCAT_THREADS_MAX = '200'
    LOGGING_LEVEL_ROOT = 'INFO'
    BENCHMARK_TOKEN = ''
}
$saved = @{}
foreach ($key in $settings.Keys) {
    $saved[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
    [Environment]::SetEnvironmentVariable($key, $settings[$key], 'Process')
}
$settings.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" } | Set-Content -LiteralPath $envFile -Encoding utf8NoBOM

$base = "http://127.0.0.1:$ApiPort"
$projectStarted = $false
$app = $null
$dataReady = $false
$completed = 0

try {
    Write-Host "Host logical processors: $([Environment]::ProcessorCount). Results: $resultFile"
    $projectStarted = $true
    & docker compose -f $compose --env-file $envFile -p $project --profile cache up -d --wait postgres redis
    if ($LASTEXITCODE -ne 0) { throw 'Temporary PostgreSQL did not start.' }

    # Counterbalance the comparison order so all baseline runs do not happen first.
    $order = @('disabled', 'enabled', 'enabled', 'disabled')
    for ($index = 0; $index -lt $order.Length; $index++) {
        $mode = $order[$index]
        $round = $index + 1
        $env:CACHE_ENABLED = if ($mode -eq 'enabled') { 'true' } else { 'false' }
        Write-Host "Round $round of $($order.Length): cache $mode"
        $stdout = Join-Path $temporary "app-$round.log"
        $stderr = Join-Path $temporary "app-$round.err"
        $app = Start-Process -FilePath java.exe -ArgumentList @('-Xms512m','-Xmx512m','-jar',('"' + $jar + '"')) -WorkingDirectory $temporary -WindowStyle Hidden -PassThru -RedirectStandardOutput $stdout -RedirectStandardError $stderr

        $ready = $false
        for ($attempt = 0; $attempt -lt 60; $attempt++) {
            try {
                $health = Invoke-RestMethod "$base/actuator/health/readiness" -NoProxy -TimeoutSec 2
                if ($health.status -eq 'UP') { $ready = $true; break }
            } catch {
                if ($app.HasExited) { break }
                Start-Sleep -Seconds 1
            }
        }
        if (-not $ready) { throw "Benchmark application did not reach readiness in round $round." }

        if (-not $dataReady) {
            $account = @{email='benchmark@example.invalid';password=[guid]::NewGuid().ToString('N');fullName='Benchmark User'}
            $registered = Invoke-RestMethod "$base/api/auth/register" -NoProxy -Method Post -ContentType 'application/json' -Body ($account | ConvertTo-Json)
            $login = Invoke-RestMethod "$base/api/auth/login" -NoProxy -Method Post -ContentType 'application/json' -Body (@{email=$account.email;password=$account.password} | ConvertTo-Json)
            $env:BENCHMARK_TOKEN = $login.accessToken
            $ownerId = [long]$registered.id
            $seed = @"
INSERT INTO categories(name,user_id)
SELECT 'Benchmark category ' || n,$ownerId FROM generate_series(1,8) AS n;
INSERT INTO expenses(amount,description,expense_date,category_id,user_id)
SELECT ((n%200)+1)::numeric / 10,'Benchmark expense ' || n,DATE '2025-01-01' + (n%365),c.id,$ownerId
FROM generate_series(1,5000) AS n
JOIN categories c ON c.user_id=$ownerId AND c.name='Benchmark category ' || (1+(n%8));
ANALYZE expenses;
ANALYZE categories;
"@
            $seed | & docker compose -f $compose --env-file $envFile -p $project exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
            if ($LASTEXITCODE -ne 0) { throw 'Benchmark data seed failed.' }
            $dataReady = $true
        }

        $url = "$base/api/budgets/summary?month=2025-12"
        $page = Invoke-RestMethod $url -NoProxy -Headers @{Authorization="Bearer $($env:BENCHMARK_TOKEN)"}
        if ($page.month -ne '2025-12' -or $page.categories.Count -ne 8) {
            throw 'Unexpected benchmark dataset or response.'
        }
        $threadEntry = Get-Content -LiteralPath $stdout | Select-String 'HTTP request completed' | Select-Object -First 1
        $thread = if ($threadEntry) { ($threadEntry.Line | ConvertFrom-Json).thread_name } else { 'unobserved' }
        Write-Host "Observed request thread: $thread"

        foreach ($level in $Concurrency) {
            Write-Host "$mode, $level workers: warming for $WarmupSeconds seconds and measuring for $MeasurementSeconds seconds"
            $line = & java -Xms128m -Xmx512m -cp $classes HttpLoadBenchmark $url $level $WarmupSeconds $MeasurementSeconds
            if ($LASTEXITCODE -ne 0) { throw "Load generator failed in round $round." }
            $metrics = $line | ConvertFrom-Csv -Header 'successes','errors','seconds','throughputRps','p50Ms','p95Ms','p99Ms'
            $row = [pscustomobject][ordered]@{
                round = $round
                mode = $mode
                concurrency = $level
                successes = $metrics.successes
                errors = $metrics.errors
                seconds = $metrics.seconds
                throughputRps = $metrics.throughputRps
                p50Ms = $metrics.p50Ms
                p95Ms = $metrics.p95Ms
                p99Ms = $metrics.p99Ms
                observedThread = $thread
            }
            $row | Export-Csv -LiteralPath $resultFile -NoTypeInformation -Encoding utf8 -Append
            $row | Format-Table -AutoSize | Out-Host
            $completed++
        }

        Stop-Process -Id $app.Id -Force
        $app.WaitForExit()
        $app.Dispose()
        $app = $null
    }
    Write-Host "Completed $completed measurements. CSV: $resultFile"
} finally {
    if ($null -ne $app) {
        if (-not $app.HasExited) { Stop-Process -Id $app.Id -Force }
        $app.Dispose()
    }
    if ($projectStarted) {
        & docker compose -f $compose --env-file $envFile -p $project --profile cache down -v | Out-Null
    }
    foreach ($key in $saved.Keys) {
        [Environment]::SetEnvironmentVariable($key, $saved[$key], 'Process')
    }
    # Remove only this run's generated private file and logs.
    Get-ChildItem -LiteralPath $temporary -File | ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force }
    Remove-Item -LiteralPath $temporary -Force
}
