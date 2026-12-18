#requires -Version 5.1
param([string]$Jdk = $env:JAVA_HOME, [string]$Output, [string]$VcVars, [switch]$Offline, [switch]$AssembleOnly,
      [string]$EngineDirectory = 'tools/jpackage', [string]$WixDirectory = 'tools/wix')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../..").Path

function Get-ComponentSubdirectory([string]$Value) {
    $relative = $Value.Replace('\','/').TrimEnd('/')
    if ([string]::IsNullOrWhiteSpace($relative) -or [IO.Path]::IsPathRooted($relative)) {
        throw "Use a directory relative to the release root: $Value"
    }
    foreach ($part in $relative.Split('/')) {
        if (!$part -or $part.EndsWith('.') -or $part.EndsWith(' ') -or $part.IndexOfAny([IO.Path]::GetInvalidFileNameChars()) -ge 0) {
            throw "Invalid component subdirectory: $Value"
        }
    }
    if ($relative -match '^(jre|JPackage\.exe)(/|$)') { throw "Reserved release path: $Value" }
    return $relative
}

$EngineDirectory = Get-ComponentSubdirectory $EngineDirectory
$WixDirectory = Get-ComponentSubdirectory $WixDirectory
if ("$EngineDirectory/".StartsWith("$WixDirectory/", [StringComparison]::OrdinalIgnoreCase) -or
    "$WixDirectory/".StartsWith("$EngineDirectory/", [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Engine and WiX directories must be separate.'
}
if (!$Jdk -or !(Test-Path "$Jdk/bin/jlink.exe") -or !(Select-String -LiteralPath "$Jdk/release" -Pattern '^JAVA_VERSION="25[."]' -Quiet)) {
    throw 'Set JAVA_HOME to a Windows x64 JDK 25.'
}
$env:JAVA_HOME = $Jdk = (Resolve-Path $Jdk).Path
if (!$Output) { $Output = "$root/dist" }
$version = ([xml](Get-Content -Raw "$root/pom.xml")).project.version
$destination = Join-Path $Output 'JPackage'
$archive = Join-Path $Output "JPackage-$version-Windows-x64.zip"
if ((Test-Path -LiteralPath $destination) -or (Test-Path -LiteralPath $archive)) {
    throw "Destination already exists. Choose a new -Output path to preserve profiles and logs: $Output"
}
Push-Location $root
try {
    if (!$AssembleOnly) {
        $flags = @('-B','-ntp')
        if ($Offline) { $flags += '-o' }
        & mvn.cmd @flags package
        if ($LASTEXITCODE) { throw 'Maven package failed' }
        # Keep an existing private runtime, including a developer-selected .NET 8 patch.
        $reuseWix = Test-Path -LiteralPath 'tools/wix/wix.exe' -PathType Leaf
        & "$PSScriptRoot/build.ps1" -Jdk $Jdk -VcVars $VcVars -Offline:$Offline -SkipWix:$reuseWix
    }
    if (!(Test-Path 'tools/wix/wix.exe')) { throw 'Run src/engine/wix/build.ps1 first.' }
    $env:DOTNET_ROOT_X64 = "$root/tools/wix/dotnet"
    $reported = & "$root/tools/wix/wix.exe" --version
    if ($LASTEXITCODE -or $reported -notmatch '^7\.0\.1(\+.*)?$') { throw "Expected WiX 7.0.1, got $reported" }
    Write-Output "WiX $reported"
    foreach ($id in 'UI','Util','BootstrapperApplications') {
        if (!(Test-Path -LiteralPath "$root/tools/wix/extensions/WixToolset.$id.wixext.dll")) { throw "Missing WiX extension $id" }
    }
    if ((Get-FileHash -LiteralPath "$root/tools/wix/OSMFEULA.txt").Hash -ne '3358af585772039e45d1192213838f906a478463ac3bb4da208ec0d874c2219b') {
        throw 'Unexpected WiX EULA. Run src/engine/wix/build.ps1.'
    }
    foreach ($dir in 'lib','config/profiles','config/templates','logs/application','logs/packaging',"$EngineDirectory/lib",'licenses/OpenJDK') {
        New-Item -ItemType Directory -Force -Path "$destination/$dir" | Out-Null
    }
    $destination = (Resolve-Path $destination).Path
    Copy-Item -LiteralPath 'target/engine/JPackage.exe' -Destination $destination
    Copy-Item -LiteralPath 'target/JPackage.jar','target/flatlaf-3.7.jar','target/gson-2.13.2.jar','target/error_prone_annotations-2.41.0.jar' -Destination "$destination/lib"
    Copy-Item -LiteralPath 'tools/jpackage/JPackage.exe' -Destination "$destination/$EngineDirectory"
    foreach ($component in 'jpackage_engine.jar','jpackage_main.dll','jpackage_ex.dll') {
        Copy-Item -LiteralPath "tools/jpackage/lib/$component" -Destination "$destination/$EngineDirectory/lib"
    }
    $wixTarget = Join-Path $destination $WixDirectory
    New-Item -ItemType Directory -Force -Path ([IO.Path]::GetDirectoryName($wixTarget)) | Out-Null
    if (Test-Path -LiteralPath $wixTarget) { throw "WiX directory conflicts with an existing release folder: $WixDirectory" }
    Copy-Item -LiteralPath 'tools/wix' -Recurse -Destination $wixTarget
    $jpackage = "$PSScriptRoot/jpackage"
    Copy-Item -LiteralPath "$jpackage/LICENSE","$jpackage/ADDITIONAL_LICENSE_INFO","$jpackage/ASSEMBLY_EXCEPTION" -Destination "$destination/licenses/OpenJDK"
    Copy-Item "$PSScriptRoot/licenses/*.txt","$jpackage/UPSTREAM.md","tools/wix/OSMFEULA.txt" -Destination "$destination/licenses"
    & "$Jdk/bin/java.exe" -cp "$destination/lib/*" "$jpackage/ex/java/Defaults.java" $destination $EngineDirectory $WixDirectory
    if ($LASTEXITCODE) { throw 'Default profiles failed' }
    $modules = 'java.base,java.desktop,java.sql,java.compiler,java.xml,jdk.crypto.ec,jdk.crypto.mscapi,jdk.zipfs,jdk.localedata,jdk.charsets,jdk.accessibility,jdk.unsupported'
    & "$Jdk/bin/jlink.exe" --module-path "$Jdk/jmods" --add-modules $modules --strip-debug --compress=zip-6 --no-header-files --no-man-pages --output "$destination/jre"
    if ($LASTEXITCODE) { throw 'jlink failed' }
    & "$destination/jre/bin/java.exe" -version
    if ($LASTEXITCODE) { throw 'JRE failed' }
    $included = & "$destination/jre/bin/java.exe" --list-modules
    if ($LASTEXITCODE -or ($included -match '^jdk\.(jpackage|jlink|jdeps|compiler|internal\.opt)@')) {
        throw 'The portable runtime must not include JDK packaging or compiler tools.'
    }
    & "$destination/$EngineDirectory/JPackage.exe" --java-home "$destination/jre" --version
    if ($LASTEXITCODE) { throw 'The standalone engine failed with the bundled JRE.' }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::CreateFromDirectory($destination,$archive,[System.IO.Compression.CompressionLevel]::Optimal,$true)
    Get-FileHash -LiteralPath $archive | Format-List
} finally { Pop-Location }
