param(
    [string]$MySqlJar = ".\mysql-connector-j.jar"
)

if (-not (Test-Path $MySqlJar)) {
    Write-Error "MySQL JDBC driver not found at '$MySqlJar'. Download mysql-connector-j-*.jar and place it in the server folder or pass -MySqlJar <path>."
    exit 1
}

javac -d out BikeGuardServer.java
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

$port = if ($env:SERVER_PORT) { $env:SERVER_PORT } else { "8080" }
Write-Host "Starting BikeGuardServer on port $port..."
java -cp "out;$MySqlJar" BikeGuardServer
