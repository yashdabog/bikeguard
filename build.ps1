param(
    [string]$JavaFxLib = $env:JAVAFX_HOME
)

if (-not $JavaFxLib) {
    Write-Error "JavaFX SDK path not set. Pass -JavaFxLib 'C:\path\to\javafx-sdk\lib' or set the JAVAFX_HOME environment variable."
    exit 1
}

if (Test-Path "$JavaFxLib\lib") {
    $JavaFxLib = "$JavaFxLib\lib"
}

$ProjectDir = $PSScriptRoot
$OutDir = Join-Path $ProjectDir "out"
$JarPath = Join-Path $ProjectDir "BikeGuardDashboard.jar"
$ManifestPath = Join-Path $ProjectDir "MANIFEST.MF"

if (Test-Path $OutDir) {
    Remove-Item $OutDir -Recurse -Force
}
New-Item -ItemType Directory -Path $OutDir | Out-Null

Write-Host "Compiling JavaFX sources..."
javac --module-path "$JavaFxLib" --add-modules javafx.controls -d "$OutDir" `
    (Join-Path $ProjectDir "SensorData.java") `
    (Join-Path $ProjectDir "BikeGuardDashboard.java")

if ($LASTEXITCODE -ne 0) {
    Write-Error "Compilation failed."
    exit $LASTEXITCODE
}

"Main-Class: BikeGuardDashboard`n" | Out-File -FilePath $ManifestPath -Encoding ascii

Write-Host "Packaging BikeGuardDashboard.jar..."
jar cfm "$JarPath" "$ManifestPath" -C "$OutDir" .

if ($LASTEXITCODE -eq 0) {
    Write-Host "Successfully built: $JarPath"
    Write-Host "Your Desktop shortcut automatically points to this updated JAR."
}
