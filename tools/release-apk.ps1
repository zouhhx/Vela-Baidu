<#
.SYNOPSIS
    Build, 16 KB zipalign, sign, and verify the public Release APK for Velora.

.DESCRIPTION
    Reads versionName/versionCode from app/build.gradle, runs release unit tests (unless
    -SkipTests is passed), builds assembleRelease, aligns with `zipalign -P 16`, signs with
    `apksigner` (reading gitignored keystore.properties if present, otherwise falling back
    to the standard local Android debug keystore whose SHA-1 is bound at Baidu console),
    and verifies signature, debuggable=false, and release manifest boundaries.

    Produces `<repo-root>\Velora-v<versionName>-public.apk` (gitignored).
#>
param(
    [switch]$SkipTests,
    [string]$OutPath = ''
)

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$gradleFile = Join-Path $root 'app\build.gradle'
$gradleText = Get-Content $gradleFile -Raw

if ($gradleText -notmatch 'versionName\s+"([^"]+)"') {
    throw "Could not parse versionName from $gradleFile"
}
$versionName = $Matches[1]
if ($gradleText -notmatch 'versionCode\s+(\d+)') {
    throw "Could not parse versionCode from $gradleFile"
}
$versionCode = $Matches[1]

Write-Host "Building Velora v$versionName (versionCode $versionCode) Release APK..."

Push-Location $root
try {
    $tasks = if ($SkipTests) { @('assembleRelease') } else { @('testReleaseUnitTest', 'assembleRelease') }
    & (Join-Path $root 'gradlew.bat') @tasks
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed (exit $LASTEXITCODE)"
    }
} finally {
    Pop-Location
}

$unsignedApk = Join-Path $root 'app\build\outputs\apk\release\app-release-unsigned.apk'
if (-not (Test-Path $unsignedApk)) {
    throw "Unsigned release APK not found: $unsignedApk"
}

$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$buildToolsRoot = Join-Path $sdk 'build-tools'
$latestBt = Get-ChildItem $buildToolsRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $latestBt) {
    throw "No Android build-tools found under $buildToolsRoot"
}

$zipalign = Join-Path $latestBt.FullName 'zipalign.exe'
$apksigner = Join-Path $latestBt.FullName 'apksigner.bat'
$aapt2 = Join-Path $latestBt.FullName 'aapt2.exe'

# Signing config: prefer gitignored keystore.properties, else local Android debug keystore
# (whose SHA-1 is bound to com.zouhu.speedlimit in Baidu console).
$ksPath = Join-Path $env:USERPROFILE '.android\debug.keystore'
$ksAlias = 'androiddebugkey'
$ksStorePass = 'android'
$ksKeyPass = 'android'

$ksPropsFile = Join-Path $root 'keystore.properties'
if (Test-Path $ksPropsFile) {
    $props = @{}
    Get-Content $ksPropsFile | ForEach-Object {
        if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
            $props[$Matches[1].Trim()] = $Matches[2].Trim()
        }
    }
    if ($props['storeFile']) { $ksPath = $props['storeFile'] }
    if ($props['keyAlias']) { $ksAlias = $props['keyAlias'] }
    if ($props['storePassword']) { $ksStorePass = $props['storePassword'] }
    if ($props['keyPassword']) { $ksKeyPass = $props['keyPassword'] }
}

if (-not (Test-Path $ksPath)) {
    throw "Keystore not found: $ksPath"
}

$alignedApk = Join-Path $root 'app\build\outputs\apk\release\app-release-aligned.apk'
$finalApk = if ($OutPath) { $OutPath } else { Join-Path $root "Velora-v$versionName-public.apk" }
Remove-Item $alignedApk -ErrorAction SilentlyContinue
Remove-Item $finalApk -ErrorAction SilentlyContinue

& $zipalign -f -P 16 4 $unsignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }
& $zipalign -c -P 16 4 $alignedApk
if ($LASTEXITCODE -ne 0) { throw 'zipalign -P 16 verification failed' }

& $apksigner sign `
    --v4-signing-enabled false `
    --ks $ksPath `
    --ks-key-alias $ksAlias `
    --ks-pass "pass:$ksStorePass" `
    --key-pass "pass:$ksKeyPass" `
    --out $finalApk `
    $alignedApk
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }
Remove-Item $alignedApk -ErrorAction SilentlyContinue

& $apksigner verify --print-certs $finalApk
if ($LASTEXITCODE -ne 0) { throw 'apksigner verify failed' }

$badging = & $aapt2 dump badging $finalApk
if (($badging | Select-String 'application-debuggable').Count -gt 0) {
    throw 'Release APK unexpectedly has debuggable=true!'
}
$manifest = & $aapt2 dump xmltree $finalApk --file AndroidManifest.xml
if (($manifest | Select-String 'ProbeActivity').Count -gt 0) {
    throw 'Release APK unexpectedly contains debug-only ProbeActivity!'
}

$fileItem = Get-Item $finalApk
$sha256 = (Get-FileHash $finalApk -Algorithm SHA256).Hash

Write-Host ''
Write-Host "Release APK ready: $($fileItem.FullName)"
Write-Host ("Size:    {0:N0} bytes ({1:N2} MiB)" -f $fileItem.Length, ($fileItem.Length / 1MB))
Write-Host "SHA-256: $sha256"
Write-Host "Version: $versionName ($versionCode) | debuggable=false | 16 KB zipalign OK"
