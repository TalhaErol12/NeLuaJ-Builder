# Run through NeLuaJ+/tools/with-test-temp.ps1. Requires JDK 21 and an Android-adapted host JAR.
param(
    [Parameter(Mandatory)][string]$Source,
    [Parameter(Mandatory)][string]$HostJar,
    [Parameter(Mandatory)][string]$Output,
    [string]$Checkout = "$PSScriptRoot/../../NeLuaJ+",
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$base = (Resolve-Path -LiteralPath "$PSScriptRoot/..").Path
$ide = (Resolve-Path -LiteralPath $Checkout).Path
$root = (Resolve-Path -LiteralPath $Source).Path
$jar = (Resolve-Path -LiteralPath $HostJar).Path
$out = [System.IO.Path]::GetFullPath($Output, (Get-Location).Path)
if (Test-Path -LiteralPath $out) { throw 'Select a fresh output directory' }
$flags = @('--no-parallel', '--max-workers=3')
if ($Offline) { $flags += '--offline' }
function Invoke-AssemblyStep([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program failed ($LASTEXITCODE)" }
}
Invoke-AssemblyStep "$ide/gradlew.bat" ($flags + @('-p', $ide, ':compiler:installDist'))
$cli = "$ide/compiler/build/install/compiler/bin/compiler.bat"
Invoke-AssemblyStep $cli @('bundle', $root, "$out/bundle")
Invoke-AssemblyStep "$base/gradlew.bat" ($flags + @('--no-daemon', '-p', $base, "-PneluaCheckout=$ide",
    "-PneluaHostJar=$jar", "-PneluaBundle=$out/bundle", ':bundle-runtime:assembleDebug'))
$apk = "$out/NeLua-standalone-debug.apk"
Copy-Item -LiteralPath "$PSScriptRoot/build/outputs/apk/debug/bundle-runtime-debug.apk" -Destination $apk
Get-FileHash -LiteralPath $apk -Algorithm SHA256 | Format-List
