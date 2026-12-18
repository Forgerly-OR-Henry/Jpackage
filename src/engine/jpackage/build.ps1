#requires -Version 5.1
param([string]$Jdk = $env:JAVA_HOME, [string]$VcVars, [switch]$JavaOnly, [switch]$NativeOnly)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../../..").Path
if ($JavaOnly -and $NativeOnly) { throw 'Choose either -JavaOnly or -NativeOnly.' }
if (!$Jdk -or !(Test-Path "$Jdk/bin/javac.exe") -or !(Test-Path "$Jdk/include/win32/jni_md.h") -or
    !(Select-String -LiteralPath "$Jdk/release" -Pattern '^JAVA_VERSION="25[."]' -Quiet)) {
    throw 'Provide a full Windows x64 JDK 25 via -Jdk or JAVA_HOME.'
}
$Jdk = (Resolve-Path -LiteralPath $Jdk).Path
if ($VcVars -and !$JavaOnly) { $VcVars = (Resolve-Path -LiteralPath $VcVars).Path }
$out = "$root/target/engine"
$lib = "$root/tools/jpackage/lib"
$main = "$PSScriptRoot/main"
$ex = "$PSScriptRoot/ex"
$classes = "$out/standalone"
$res = "$classes/jdk/jpackage/internal/resources"
$catalog = "$root/src/gui/main/resources/gold/debug/packager/language/messages"
New-Item -ItemType Directory -Force -Path $lib,$res | Out-Null

function Invoke-Checked([string]$File, [string[]]$Arguments) {
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$File failed with exit code $LASTEXITCODE" }
}
Push-Location $out
try {
    if (!$JavaOnly) {
        if (!(Get-Command cl.exe -ErrorAction SilentlyContinue) -or $env:VSCMD_ARG_TGT_ARCH -ne 'x64') {
            if (!$VcVars) {
                $vswhere = "$([Environment]::GetFolderPath('ProgramFilesX86'))\Microsoft Visual Studio\Installer\vswhere.exe"
                $vs = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
                $VcVars = "$vs\VC\Auxiliary\Build\vcvars64.bat"
            }
            if (!(Test-Path -LiteralPath $VcVars)) { throw 'MSVC x64 not found. Supply -VcVars <vcvars64.bat>.' }
            $vars = & $env:ComSpec /d /s /c ('"call "' + $VcVars + '" >nul && set"')
            if ($LASTEXITCODE) { throw 'vcvars64 failed' }
            foreach ($line in $vars) {
                if ($line -match '^([^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process') }
            }
        }
        $includes = @('share/native/applauncher','share/native/common','windows/native/common','windows/native/applauncher')
        $sources = foreach ($dir in $includes) {
            Get-ChildItem "$main/$dir" -File | Where-Object { $_.Extension -in '.cpp','.c' -and $_.Name -ne 'WinLauncher.cpp' }
        }
        $flags = @('/nologo','/utf-8','/O2','/MT','/EHsc','/std:c++17','/DUNICODE','/D_UNICODE','/D_WIN32_WINNT=0x0A00',
                   "/I$Jdk/include","/I$Jdk/include/win32") + @($includes | ForEach-Object { "/I$main/$_" })
        $libs = @('msi.lib','ole32.lib','shell32.lib','shlwapi.lib','user32.lib','advapi32.lib','version.lib')
        Invoke-Checked cl.exe ($flags + '/c' + $sources.FullName)
        $objects = @($sources | ForEach-Object { $_.BaseName + '.obj' })
        $launcher = "$main/windows/native/applauncher/WinLauncher.cpp"
        Invoke-Checked cl.exe ($flags + $launcher + $objects + $libs + "/Fe:$res/jpackageapplauncher.exe" + '/link' + '/SUBSYSTEM:CONSOLE' + '/IMPLIB:console.lib')
        Invoke-Checked cl.exe ($flags + '/DJP_LAUNCHERW' + $launcher + $objects + $libs + "/Fe:$res/jpackageapplauncherw.exe" + '/link' + '/SUBSYSTEM:WINDOWS' + '/IMPLIB:window.lib')
        $jni = Get-ChildItem -LiteralPath "$main/windows/native/libjpackage" -Filter '*.cpp' -File
        $extensions = Get-ChildItem -LiteralPath "$ex/native/libjpackage_ex" -Filter '*.cpp' -File
        $common = @($sources | Where-Object { $_.Directory.Name -eq 'common' } | ForEach-Object { $_.BaseName + '.obj' })
        Invoke-Checked cl.exe ($flags + '/LD' + $jni.FullName + $common + $libs + "/Fe:$lib/jpackage_main.dll" + '/link' + '/IMPLIB:jpackage_main.lib')
        Invoke-Checked cl.exe ($flags + '/LD' + $extensions.FullName + "/Fe:$lib/jpackage_ex.dll" + '/link' + '/IMPLIB:jpackage_ex.lib')
        $entry = "$ex/native/launcher/Entry.cpp"
        Invoke-Checked cl.exe ($flags + $entry + "/Fe:$root/tools/jpackage/JPackage.exe" + '/link' + '/SUBSYSTEM:CONSOLE' + '/IMPLIB:console.lib')
        # The desktop launcher also needs an error message if the JVM cannot start.
        $strings = foreach ($file in 'Messages.properties','Messages_zh_CN.properties') {
            $line = Select-String -LiteralPath "$catalog/$file" -Pattern '^startup\.launcher=' -Encoding UTF8
            if (!$line) { throw "Missing startup.launcher in $file" }
            $id = if ($file -eq 'Messages.properties') { 101 } else { 102 }
            $value = $line.Line.Substring('startup.launcher='.Length).Replace('"','""')
            '    {0} "{1}"' -f $id,$value
        }
        [IO.File]::WriteAllLines("$out/DesktopMessages.rc", (@('STRINGTABLE','BEGIN') + $strings + 'END'), [Text.UTF8Encoding]::new($false))
        Invoke-Checked rc.exe @('/nologo','/c65001','/I',$out,'/I',"$root/src/gui/main/resources/icons",'/fo','Desktop.res',"$ex/native/launcher/Desktop.rc")
        Invoke-Checked cl.exe ($flags + '/DDESKTOP' + $entry + 'Desktop.res' + 'user32.lib' + "/Fe:$out/JPackage.exe" + '/link' + '/SUBSYSTEM:WINDOWS')
    }
    if (!$NativeOnly) {
        foreach ($launcher in 'jpackageapplauncher.exe','jpackageapplauncherw.exe') {
            if (!(Test-Path -LiteralPath "$res/$launcher")) { throw 'Build native launchers first.' }
        }
        # Compile both jdk package trees together. Defaults.java only runs during release assembly.
        $dirs = @("$main/share/classes","$main/windows/classes","$ex/java")
        $java = foreach ($dir in $dirs) {
            foreach ($file in Get-ChildItem "$dir/jdk" -Recurse -File) {
                if ($file.Extension -eq '.java') { $file.FullName }
                else {
                    $dest = Join-Path $classes $file.FullName.Substring($dir.Length + 1)
                    New-Item -ItemType Directory -Path (Split-Path $dest) -Force | Out-Null
                    Copy-Item -LiteralPath $file.FullName -Destination $dest
                }
            }
        }
        $gui = "$root/src/gui/main/java"
        $java += "$gui/gold/debug/packager/engine/Wix.java"
        $java += "$gui/gold/debug/packager/util/WindowsPath.java"
        $java += "$gui/gold/debug/packager/language/MessageCatalog.java"
        $messages = "$classes/gold/debug/packager/language/messages"
        New-Item -ItemType Directory -Force -Path $messages | Out-Null
        Copy-Item -LiteralPath "$catalog/Messages.properties","$catalog/Messages_zh_CN.properties" -Destination $messages
        $sources = @($java | ForEach-Object { '"' + $_.Replace('\','/') + '"' })
        [IO.File]::WriteAllLines("$out/sources.txt", $sources, [Text.UTF8Encoding]::new($false))
        Invoke-Checked "$Jdk/bin/javac.exe" @('-encoding','UTF-8','--limit-modules','java.base,java.xml','-d',$classes,'@sources.txt')
        Invoke-Checked "$Jdk/bin/jar.exe" @('--create','--file',"$lib/jpackage_engine.jar",'--manifest',"$ex/resources/jpackage_engine.mf",
                '-C',$classes,'jdk','-C',$classes,'gold','-C',"$ex/resources",'META-INF')
    }
    if (!$JavaOnly -and !$NativeOnly) {
        Invoke-Checked "$root/tools/jpackage/JPackage.exe" @('--java-home',$Jdk,'--version')
    }
} finally { Pop-Location }
Write-Output 'JPackage build complete.'
