#requires -Version 5.1
# Compatibility entry point for existing build commands.
param([string]$PackageDir, [string]$Dotnet, [string]$Runtime, [switch]$Offline)
& "$PSScriptRoot/wix/build.ps1" @PSBoundParameters
