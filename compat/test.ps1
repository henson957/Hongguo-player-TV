param(
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [Parameter(Mandatory=$true)][string]$JsonJar,
    [string]$LocalMp4,
    [string]$DesktopConscrypt,
    [string]$Ffmpeg,
    [switch]$TlsOnly
)

$ErrorActionPreference = 'Stop'
$deps = Join-Path $PSScriptRoot 'dependencies'
$sharedLibs = Join-Path $PSScriptRoot '../app/libs'
$build = Join-Path $PSScriptRoot 'build'
$assets = Join-Path $PSScriptRoot '../app/src/main/assets'
$testClasses = Join-Path $build 'probe-classes'
$conscrypt = if ($DesktopConscrypt) { $DesktopConscrypt } else { "$build/conscrypt/classes.jar" }
$classpath = @($testClasses, "$build/app-classes.jar", "$build/content-core.jar", $JsonJar, $conscrypt,
    "$deps/okhttp-3.12.13.jar", "$deps/okio-1.15.0.jar", "$deps/jsoup-1.13.1.jar",
    "$sharedLibs/kotlin-stdlib-1.9.24.jar", "$sharedLibs/bcprov-jdk18on-1.79.jar") -join ';'
New-Item -ItemType Directory -Force -Path $testClasses | Out-Null
& "$JavaHome/bin/javac.exe" -encoding UTF-8 -cp $classpath -d $testClasses `
    "$PSScriptRoot/testing/android/util/Base64.java" "$PSScriptRoot/testing/CompatibilityProbe.java"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

if ($TlsOnly) {
    if (!$DesktopConscrypt) { throw 'TlsOnly requires DesktopConscrypt' }
    & "$JavaHome/bin/java.exe" '-Dfile.encoding=UTF-8' -cp $classpath dev.local.hongguotv.legacy.CompatibilityProbe tls $assets
} elseif ($DesktopConscrypt) {
    $arguments = @('-Dfile.encoding=UTF-8', '-cp', $classpath, 'dev.local.hongguotv.legacy.CompatibilityProbe', 'online', $assets)
    if ($Ffmpeg) { $arguments += $Ffmpeg }
    & "$JavaHome/bin/java.exe" @arguments
} elseif ($LocalMp4) {
    # Exercise the same synthetic route and cache fixtures as the modern engine with OkHttp 3.
    $source = Get-Content -LiteralPath "$PSScriptRoot/../vendor/hgtv/android/core/src/test/java/ResilienceCheck.java" -Raw -Encoding utf8
    $source = $source -replace 'ResponseBody\.create\((\w+),null\)', 'ResponseBody.create(null,$1)'
    [IO.File]::WriteAllText("$build/ResilienceCheck.java", $source)
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -cp $classpath -d $testClasses "$build/ResilienceCheck.java" "$PSScriptRoot/testing/RuntimeRouteCheck.java"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    foreach ($check in 'dev.local.hongguotv.RuntimeRouteCheck', 'ResilienceCheck') {
        & "$JavaHome/bin/java.exe" '-Dfile.encoding=UTF-8' -cp $classpath $check
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    $arguments = @('-Dfile.encoding=UTF-8', '-cp', $classpath, 'dev.local.hongguotv.legacy.CompatibilityProbe', 'offline', $assets, $LocalMp4)
    if ($Ffmpeg) { $arguments += $Ffmpeg }
    & "$JavaHome/bin/java.exe" @arguments
} else {
    & "$JavaHome/bin/java.exe" '-Dfile.encoding=UTF-8' -cp $classpath dev.local.hongguotv.legacy.CompatibilityProbe certificates $assets
}
exit $LASTEXITCODE
