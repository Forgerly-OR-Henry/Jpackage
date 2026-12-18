#requires -Version 5.1
# Optional, read-only comparison. Normal builds never contact GitHub.
$ErrorActionPreference = 'Stop'
$api = 'https://api.github.com/repos/openjdk/jdk25u/git'
$commit = '405a5699ebd097464ed3fc9345414b0774a2edc9'
$main = (Resolve-Path -LiteralPath "$PSScriptRoot/main").Path

function Read-Tree([string]$Id, [switch]$Recursive) {
    $url = "$api/trees/$Id"
    if ($Recursive) { $url += '?recursive=1' }
    $result = Invoke-RestMethod -Uri $url -TimeoutSec 30
    if ($result.truncated -or !$result.tree) { throw "Incomplete Git tree: $url" }
    $result.tree
}

function Get-BlobId([string]$Path) {
    # Git hashes the object header and the original bytes, including line endings.
    $bytes = [IO.File]::ReadAllBytes($Path)
    $header = [Text.Encoding]::ASCII.GetBytes("blob $($bytes.Length)`0")
    $sha1 = [Security.Cryptography.SHA1]::Create()
    try {
        [BitConverter]::ToString($sha1.ComputeHash($header + $bytes)).Replace('-', '').ToLowerInvariant()
    } finally { $sha1.Dispose() }
}

$root = Read-Tree $commit
$src = Read-Tree ($root | Where-Object path -CEQ 'src').sha
$module = Read-Tree ($src | Where-Object path -CEQ 'jdk.jpackage').sha -Recursive
$expected = [Collections.Generic.Dictionary[string,string]]::new([StringComparer]::Ordinal)
foreach ($item in $module) {
    if ($item.type -eq 'blob' -and $item.path -cmatch '^(share|windows)/') {
        $expected.Add($item.path, $item.sha)
    }
}
if (!$expected.Count) { throw 'No upstream JPackage files found.' }
$total = $expected.Count
$changed = 0
$extra = 0
foreach ($file in Get-ChildItem -LiteralPath $main -Recurse -File -Force) {
    $path = $file.FullName.Substring($main.Length + 1).Replace('\','/')
    if (!$expected.ContainsKey($path)) {
        Write-Output "Extra in main: $path"
        $extra++
        continue
    }
    if ((Get-BlobId $file.FullName) -ne $expected[$path]) {
        Write-Output "Modified: $path"
        $changed++
    }
    [void]$expected.Remove($path)
}
foreach ($path in $expected.Keys) { Write-Output "Missing: $path" }
if ($extra -or $expected.Count) { throw 'The main file set differs from OpenJDK share/ and windows/.' }
foreach ($name in 'LICENSE','ASSEMBLY_EXCEPTION','ADDITIONAL_LICENSE_INFO') {
    if ((Get-BlobId "$PSScriptRoot/$name") -ne ($root | Where-Object path -CEQ $name).sha) {
        throw "License file differs from OpenJDK: $name"
    }
}
Write-Output "OpenJDK $commit - $total paths, $($total - $changed) identical, $changed modified. License files match."
