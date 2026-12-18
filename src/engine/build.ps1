#requires -Version 5.1
# Build both engines. The two incremental switches only affect JPackage.
param([string]$Jdk = $env:JAVA_HOME, [string]$VcVars, [switch]$JavaOnly, [switch]$NativeOnly,
      [string]$PackageDir, [string]$Dotnet, [string]$Runtime, [switch]$Offline, [switch]$SkipWix)
$ErrorActionPreference = 'Stop'

& "$PSScriptRoot/jpackage/build.ps1" -Jdk $Jdk -VcVars $VcVars -JavaOnly:$JavaOnly -NativeOnly:$NativeOnly
if (!$SkipWix -and !$JavaOnly -and !$NativeOnly) {
    $wixOptions = @{ Offline = $Offline }
    foreach ($name in 'PackageDir','Dotnet','Runtime') {
        if ($PSBoundParameters.ContainsKey($name)) { $wixOptions[$name] = $PSBoundParameters[$name] }
    }
    & "$PSScriptRoot/wix/build.ps1" @wixOptions
}
