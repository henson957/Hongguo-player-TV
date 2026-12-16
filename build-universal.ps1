param(
    [Parameter(Mandatory=$true)][string]$KotlinTools,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$AndroidSdk = $env:ANDROID_HOME,
    [switch]$UseBuiltModern
)

$ErrorActionPreference = 'Stop'
if (!$JavaHome -or !$AndroidSdk) { throw 'Set JAVA_HOME and ANDROID_HOME first.' }
$tools = Join-Path $AndroidSdk 'build-tools/35.0.0'
$android = Join-Path $AndroidSdk 'platforms/android-35/android.jar'
$KotlinTools = (Resolve-Path -LiteralPath $KotlinTools).Path
$java = Join-Path $JavaHome 'bin/java.exe'
$signer = Join-Path $tools 'lib/apksigner.jar'
function Invoke-CheckedTool([string]$Executable, [string[]]$Options) {
    & $Executable @Options
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path $Executable -Leaf) exited with $LASTEXITCODE" }
}

Push-Location -LiteralPath $PSScriptRoot
try {
    if (!$UseBuiltModern) {
        $env:JAVA_HOME = $JavaHome
        $env:ANDROID_HOME = $AndroidSdk
        & ./build-local.ps1
    }
    $output = Get-Content -LiteralPath app/build/outputs/apk/release/output-metadata.json -Raw | ConvertFrom-Json
    if ($output.applicationId -ne 'dev.local.hongguotv' -or $output.minSdkVersionForDexing -ne 23) {
        throw 'Unexpected modern application or SDK threshold'
    }
    $version = $output.elements[0]
    & ./compat/build-code.ps1 -JavaHome $JavaHome -AndroidSdk $AndroidSdk -KotlinTools $KotlinTools
    # The final manifest uses the exact resource IDs already assigned to the modern engine.
    $ids = 'app/build/intermediates/stable_resource_ids_file/release/processReleaseResources/stableIds.txt'
    Invoke-CheckedTool "$tools/aapt2.exe" @('compile', '--dir', 'app/src/main/res', '-o', 'compat/build/res.zip')
    Invoke-CheckedTool "$tools/aapt2.exe" @('link', '-I', $android, '--manifest', 'compat/AndroidManifest.xml',
        '--version-code', $version.versionCode, '--version-name', $version.versionName,
        '--stable-ids', $ids, '--emit-ids', 'compat/build/linked.txt',
        '-o', 'compat/build/resources.apk', 'compat/build/res.zip')
    $assigned = Get-Content -LiteralPath $ids
    foreach ($resource in Get-Content -LiteralPath 'compat/build/linked.txt') {
        if ($resource -and $resource -notin $assigned) { throw "Resource ID mismatch for $resource" }
    }
    $table = & "$tools/aapt2.exe" dump resources 'app/build/outputs/apk/release/app-release.apk'
    if ($LASTEXITCODE -ne 0) { throw 'Could not inspect release resources' }
    $table | Set-Content -LiteralPath 'compat/build/release-resources.txt' -Encoding utf8
    Invoke-CheckedTool 'python.exe' @('compat/merge.py')
    Invoke-CheckedTool "$tools/zipalign.exe" @('-f', '-P', '16', '4', 'compat/build/unsigned.apk', 'compat/build/aligned.apk')
    $apk = "compat/build/Baozi-TV-$($version.versionName).apk"
    Invoke-CheckedTool $java @('-jar', $signer, 'sign', '--ks', 'signing/test-build.jks',
        '--ks-key-alias', 'hongguo-tv-test', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
        '--min-sdk-version', '19', '--v1-signing-enabled', 'true', '--v2-signing-enabled', 'true',
        '--v3-signing-enabled', 'true', '--v4-signing-enabled', 'false', '--out', $apk, 'compat/build/aligned.apk')
    Invoke-CheckedTool $java @('-jar', $signer, 'verify', '--min-sdk-version', '19', '--verbose', $apk)
    Invoke-CheckedTool "$tools/zipalign.exe" @('-c', '-P', '16', '4', $apk)
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk
} finally { Pop-Location }
