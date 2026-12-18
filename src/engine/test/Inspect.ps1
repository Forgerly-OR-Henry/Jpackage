#requires -Version 5.1
param([Parameter(Mandatory)][string]$Samples,[Parameter(Mandatory)][string]$Output,[switch]$AcceptWix7Eula,[string]$WixDirectory)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../../..").Path
if (!$AcceptWix7Eula) { throw 'Review the bundled OSMFEULA.txt before supplying -AcceptWix7Eula' }
if (!$WixDirectory) { $WixDirectory = "$root/tools/wix" }
$WixDirectory = (Resolve-Path -LiteralPath $WixDirectory).Path
$env:DOTNET_ROOT_X64 = "$WixDirectory/dotnet"
$wix = "$WixDirectory/wix.exe"
$paths = ConvertFrom-StringData -StringData (Get-Content -LiteralPath "$PSScriptRoot/paths.properties" -Raw -Encoding UTF8)
if (Test-Path -LiteralPath $Output) { throw 'Choose a new test output path' }
if (!('JPackage.Testing.Installer' -as [type])) {
    Add-Type -Namespace JPackage.Testing -Name Installer -MemberDefinition @'
[System.Runtime.InteropServices.DllImport("msi.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
public static extern uint MsiVerifyPackage(string path);
'@
}
function Expand-Image($Node, [string]$Folder, [string]$Cab) {
    New-Item -ItemType Directory -Force -Path $Folder | Out-Null
    foreach($dir in $Node.SelectNodes('./*[local-name()="Directory"]')) {
        Expand-Image $dir (Join-Path $Folder $dir.GetAttribute('Name')) $Cab
    }
    foreach($file in $Node.SelectNodes('./*[local-name()="Component"]/*[local-name()="File"]')) {
        Copy-Item -LiteralPath (Join-Path $Cab $file.Id) -Destination (Join-Path $Folder $file.GetAttribute('Name'))
    }
}
function Compare-Content([string]$A, [string]$B) {
    if ((Get-FileHash -LiteralPath $A).Hash -ne (Get-FileHash -LiteralPath $B).Hash) { throw "Hash mismatch $A" }
}
if (!(Test-Path -LiteralPath (Join-Path $Samples 'Folder') -PathType Container)) { throw 'Folder test data missing' }
foreach ($dir in Get-ChildItem -LiteralPath $Samples -Directory) {
    $folder = $dir.Name -eq 'Folder'
    if (!$folder -and $dir.Name -notmatch '^Java [0-9]+$') { continue }
    $packages = @(Get-ChildItem -LiteralPath $dir.FullName -File)
    if (@($packages | Where-Object Extension -eq '.exe').Count -ne 1 -or
        @($packages | Where-Object Extension -eq '.msi').Count -ne [int](!$folder)) {
        throw "Expected installer outputs missing: $dir"
    }
    foreach ($inputFile in $packages) {
        $appName = if ($folder) { $paths.name } else { 'Demo' + $dir.Name.Split(' ')[1] }
        $defaultPath = if ($folder -or $inputFile.Extension -eq '.msi') { 'D:\Gold Apps\' + $appName } else { '[ProgramFiles64Folder]Gold Apps\' + $appName }
        $expected = if ($folder) { 'My app.exe' } else { 'Run.exe' }
        $dest = (New-Item -ItemType Directory -Path "$Output/$($dir.Name)/$($inputFile.Extension.TrimStart('.'))" -Force).FullName
        $msi = $inputFile.FullName
        if ($inputFile.Extension -eq '.exe') {
            & $wix burn extract -acceptEula wix7 $inputFile.FullName -o "$dest/payload" -oba "$dest/ba"
            if ($LASTEXITCODE) { throw "Bundle extraction failed: $inputFile" }
            $msi = (Get-ChildItem "$dest/payload" -Filter '*.msi' -Recurse).FullName
            $manifest = [xml](Get-Content "$dest/ba/BootstrapperApplicationData.xml" -Raw)
            if ($manifest.GetElementsByTagName('WixPayloadProperties')[0].Container -ne 'WixAttachedContainer') { throw 'External MSI' }
            $burn = [xml](Get-Content "$dest/ba/manifest.xml" -Raw -Encoding utf8)
            $install = $burn.BurnManifest.Chain.MsiPackage.MsiProperty | Where-Object Id -eq 'INSTALLFOLDER'
            if ($install.Value -ne '[InstallFolder]') { throw 'Install path not passed to MSI' }
            $default = $burn.BurnManifest.Variable | Where-Object Id -eq 'InstallFolder'
            if ($default.Value -ne $defaultPath) { throw "Unexpected default path: $($default.Value)" }
            $run = $burn.BurnManifest.Variable | Where-Object Id -eq 'LaunchTarget'
            $working = $burn.BurnManifest.Variable | Where-Object Id -eq 'LaunchWorkingFolder'
            if ($run.Value -ne ('[InstallFolder]\bin\' + $expected) -or $working.Value -ne '[InstallFolder]\bin') {
                throw 'Incorrect launch target or working folder'
            }
            $hidden = $manifest.GetElementsByTagName('WixStdbaOptions')[0].SuppressOptionsUI -eq '1'
            if ($hidden -eq $folder -or ($folder -and !(Select-String -LiteralPath "$dest/ba/thm.xml" -SimpleMatch 'Name="BrowseButton"' -Quiet))) {
                throw 'Unexpected install folder chooser setting'
            }
        }
        $status = [JPackage.Testing.Installer]::MsiVerifyPackage($msi)
        if ($status) { throw "Windows Installer rejected $msi ($status)" }
        & $wix msi decompile -acceptEula wix7 $msi -o "$dest/check.wxs" -x "$dest/files"
        if ($LASTEXITCODE) { throw "MSI extraction failed: $inputFile" }
        $xml = [xml](Get-Content "$dest/check.wxs" -Raw -Encoding utf8)
        $shortcuts = $xml.GetElementsByTagName('Shortcut')
        if ($shortcuts.Count -ne 3 -or @($shortcuts.Directory) -notcontains 'StartupFolder' -or
                @($shortcuts.Directory) -notcontains 'ProgramMenuFolder' -or
                @($shortcuts.Directory) -notcontains 'DesktopFolder') { throw 'Shortcut records missing' }
        foreach ($shortcut in $shortcuts) {
            if ($shortcut.ParentNode.File.Name -ne $expected -or
                    $shortcut.WorkingDirectory -ne $shortcut.ParentNode.ParentNode.Id) {
                throw 'Shortcut points to wrong file or directory'
            }
        }
        $node = $xml.SelectSingleNode('//*[@Id="INSTALLFOLDER" and local-name()="Directory"]')
        if ($node.GetAttribute('Name') -ne $appName) { throw 'Unexpected installation directory name' }
        if ($folder -or $inputFile.Extension -eq '.msi') {
            $action = $xml.SelectSingleNode('//*[@Id="SetINSTALLFOLDER" and local-name()="CustomAction"]')
            $sequence = $xml.SelectNodes('//*[@Action="SetINSTALLFOLDER" and @Before="CostFinalize" and @Condition="NOT INSTALLFOLDER AND NOT Installed"]')
            if ($action.Value -ne $defaultPath -or $sequence.Count -ne 2) { throw 'Incorrect MSI default or override condition' }
        } elseif ($node.ParentNode.GetAttribute('Name') -ne 'Gold Apps' -or $node.ParentNode.ParentNode.Id -ne 'ProgramFiles64Folder') {
            throw 'Incorrect relative install folder'
        }
        $image = "$dest/reconstructed"
        Expand-Image $node $image "$dest/files/File"
        if ($folder) {
            $original = Join-Path $Samples $paths.folder
            foreach ($file in Get-ChildItem $original -File -Recurse) {
                Compare-Content $file.FullName (Join-Path $image $file.FullName.Substring((Resolve-Path $original).Path.Length + 1))
            }
            if (!(Test-Path "$image/data/empty" -PathType Container)) { throw 'Empty directory missing' }
            $marker = "$dest/launcher.txt"
            $proc = Start-Process -FilePath "$image/bin/My app.exe" -ArgumentList ('"' + $marker + '"') -WindowStyle Hidden -WorkingDirectory "$image/bin" -PassThru
            try {
                if (!$proc.WaitForExit(40000) -or $proc.ExitCode -ne 0 -or (Get-Content -Raw $marker) -ne 'hello:25:ok') {
                    throw 'Folder payload launch failed'
                }
            } finally {
                if (!$proc.HasExited) { $proc.Kill(); $proc.WaitForExit() }
            }
        } else {
            $v = $dir.Name.Split(' ')[1]
            $reference = @(Get-ChildItem -LiteralPath $dir.FullName -Directory)
            if ($reference.Count -ne 1) { throw 'Expected a single relocated app image' }
            $cfg = Join-Path $reference[0].FullName 'settings/nested/app.cfg'
            if (Test-Path -LiteralPath $cfg) {
                Compare-Content $cfg "$image/settings/nested/app.cfg"
            } elseif ((Test-Path -LiteralPath "$image/settings") -or (Get-ChildItem -LiteralPath $image -Filter '*.cfg' -File -Recurse |
                    Where-Object { $_.FullName -notlike '*\core\java\runtime\*' })) {
                throw "Unexpected configuration file or folder in $inputFile"
            }
            Compare-Content "$Samples/$($paths.sample)/start.jar" "$image/core/lib/entry.jar"
            Compare-Content "$Samples/$($paths.sample)/helper lib.jar" "$image/$($paths.dependency)"
            $text = & "$image/bin/Run.exe"
            if ($LASTEXITCODE -or $text -ne ("hello:" + $v + ":ok")) { throw "Failed to launch $inputFile : $text" }
        }
        Write-Output "PASS $($inputFile.Name) $($xml.GetElementsByTagName('File').Count) files"
    }
}
