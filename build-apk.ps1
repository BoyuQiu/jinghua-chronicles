$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
try {
    & java tools/AndroidBuild.java @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
