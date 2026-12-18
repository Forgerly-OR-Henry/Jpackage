#requires -Version 5.1
param([string]$PackageDir, [string]$Dotnet = "$env:ProgramFiles\dotnet", [string]$Runtime = '8.0.21', [switch]$Offline)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../../..").Path
$wix = "$root/tools/wix"
$hashes = [ordered]@{
    'wix' = '25209a1f73b20106621f11abe5e1a4e87c1d9f5c596795d246de7bb64446df17'
    'wixtoolset.ui.wixext' = '4bcb634063d9db9f085f80dae9766083b0f6251aa951c8084ea6b7c3e0399293'
    'wixtoolset.util.wixext' = 'e654f578e0a7d433819fe4cc343f9e37cb14f600fa061a6480857ba51334a075'
    'wixtoolset.bal.wixext' = 'b86e8c4e708b112ad9df250373158ef33e7857a25c98539260f3970ac57c9543'
}
$version = '7.0.1'
if (!$PackageDir) { $PackageDir = "$root/target/wix-$version" }
if ($Runtime -notmatch '^8\.0\.\d+$') { throw 'Use a .NET 8 x64 runtime.' }
foreach ($file in @("host/fxr/$Runtime/hostfxr.dll","shared/Microsoft.NETCore.App/$Runtime/coreclr.dll")) {
    if (!(Test-Path -LiteralPath "$Dotnet/$file")) { throw "Missing .NET runtime component $Dotnet/$file" }
}
if ((Test-Path -LiteralPath "$wix/wix.exe") -and
    (Get-FileHash -LiteralPath "$wix/wix.exe").Hash -ne '2872c6348e81a31fe15c1e7daf3ab421df356950a98c01cb35bf2a033cfab5dd') {
    throw "Unexpected WiX installation in $wix. Use a clean tools/wix directory."
}
if (!$Offline) { New-Item -ItemType Directory -Force -Path $PackageDir | Out-Null }
foreach ($id in $hashes.Keys) {
    $package = Join-Path $PackageDir "$id.zip"
    if (!(Test-Path -LiteralPath $package)) {
        if ($Offline) { throw "Missing WiX package in offline mode: $package" }
        Invoke-WebRequest "https://api.nuget.org/v3-flatcontainer/$id/$version/$id.$version.nupkg" -OutFile $package -UseBasicParsing
    }
    if ((Get-FileHash -LiteralPath $package).Hash -ne $hashes[$id]) { throw "SHA256 mismatch: $package" }
}
New-Item -ItemType Directory -Force -Path "$wix/extensions" | Out-Null
foreach ($id in $hashes.Keys) {
    $package = Join-Path $PackageDir "$id.zip"
    if ($id -eq 'wix') {
        tar.exe -xf $package -C $wix 'OSMFEULA.txt'
        if ($LASTEXITCODE) { throw 'Missing WiX EULA' }
        Copy-Item -LiteralPath "$PSScriptRoot/../licenses/WiX.txt" -Destination "$wix/LICENSE.TXT"
        tar.exe -xf $package -C $wix --strip-components=3 'tools/net8.0/any/*'
    } else {
        tar.exe -xf $package -C "$wix/extensions" --strip-components=1 'wixext7/*'
    }
    if ($LASTEXITCODE) { throw "Cannot extract $package" }
}
foreach ($part in @("host/fxr/$Runtime", "shared/Microsoft.NETCore.App/$Runtime")) {
    New-Item -ItemType Directory -Force -Path "$wix/dotnet/$part" | Out-Null
    Copy-Item -Recurse -Force "$Dotnet/$part/*" "$wix/dotnet/$part"
}
Copy-Item "$Dotnet/LICENSE.txt","$Dotnet/ThirdPartyNotices.txt" "$wix/dotnet"
$previousRoot = $env:DOTNET_ROOT
$previousX64 = $env:DOTNET_ROOT_X64
try {
    $env:DOTNET_ROOT_X64 = "$wix/dotnet"
    $env:DOTNET_ROOT = $env:DOTNET_ROOT_X64
    $reported = & "$wix/wix.exe" --version
    if ($LASTEXITCODE -or $reported -notmatch '^7\.0\.1(\+.*)?$') { throw "Expected WiX $version, got $reported" }
} finally {
    $env:DOTNET_ROOT = $previousRoot
    $env:DOTNET_ROOT_X64 = $previousX64
}
Write-Output "WiX $reported ready"
