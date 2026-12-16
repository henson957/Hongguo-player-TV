param(
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [Parameter(Mandatory=$true)][string]$AndroidSdk,
    [Parameter(Mandatory=$true)][string]$KotlinTools
)

$ErrorActionPreference = 'Stop'
$jdk = Join-Path $JavaHome 'bin'
$tools = Join-Path $AndroidSdk 'build-tools/35.0.0'
$deps = Join-Path $PSScriptRoot 'dependencies'
$api10 = Join-Path $deps 'android-10.jar'
$appDir = Join-Path $PSScriptRoot 'app/src/main'
$buildDir = Join-Path $PSScriptRoot 'build'
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null

function Invoke-Checked([string]$Executable, [string[]]$Options) {
    & $Executable @Options
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path $Executable -Leaf) exited with $LASTEXITCODE" }
}

$conscrypt = Join-Path $buildDir 'conscrypt'
if (!(Test-Path -LiteralPath (Join-Path $conscrypt 'classes.jar'))) {
    [IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $deps 'conscrypt-android-2.5.2.aar'), $conscrypt)
}

$sharedLibs = Join-Path $PSScriptRoot '../app/libs'
$runtime = Join-Path $sharedLibs 'kotlin-stdlib-1.9.24.jar'
$libraries = @(
    "$deps/okhttp-3.12.13.jar", "$deps/okio-1.15.0.jar", "$deps/jsoup-1.13.1.jar",
    "$sharedLibs/bcprov-jdk18on-1.79.jar", $runtime, "$conscrypt/classes.jar"
)
$compiler = @(Get-ChildItem -LiteralPath $KotlinTools -Filter '*.jar' | ForEach-Object FullName) + $runtime
$core = Join-Path $buildDir 'content-core.jar'
# Compile one copy of the shared sources against each runtime's own Android and HTTP APIs.
$sharedCore = Join-Path $PSScriptRoot '../vendor/hgtv/android/core/src/main/kotlin/com/hgtv/star/core'
$sharedList = Join-Path $PSScriptRoot 'core/shared-sources.txt'
$shared = @(Get-Content -LiteralPath $sharedList | ForEach-Object { Get-Item -LiteralPath (Join-Path $sharedCore $_) })
$local = @(Get-ChildItem -LiteralPath "$PSScriptRoot/core/src" -Recurse -Filter '*.kt')
$sources = @(($local + $shared) | Sort-Object Name)
if (@($sources | Group-Object Name | Where-Object Count -gt 1).Count) { throw 'Duplicate Kotlin source in compatibility build' }
$inputs = $sources + @(Get-Item -LiteralPath ($libraries + $api10 + $sharedList + $PSCommandPath))
$compiled = Get-Item -LiteralPath $core -ErrorAction SilentlyContinue
if (!$compiled -or @($inputs | Where-Object LastWriteTimeUtc -gt $compiled.LastWriteTimeUtc).Count -gt 0) {
    Invoke-Checked "$jdk/java.exe" (@('-Xmx768m', '-cp', ($compiler -join ';'),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-Xjdk-release=8',
        '-classpath', (($libraries + $api10) -join ';'), '-d', $core) + @($sources | ForEach-Object FullName))
}

$classes = Join-Path $buildDir ('app-classes-' + [Guid]::NewGuid().ToString('N').Substring(0,8))
New-Item -ItemType Directory -Path $classes | Out-Null
$lambdaStubs = Join-Path $buildDir 'javac-invoke.jar'
if (!(Test-Path -LiteralPath $lambdaStubs)) {
    $jdkClasses = Join-Path $buildDir 'javac-jdk'
    if (!(Test-Path -LiteralPath "$jdkClasses/classes/java/lang/invoke/MethodHandles.class")) {
        Invoke-Checked "$jdk/jmod.exe" @('extract', '--dir', $jdkClasses, "$JavaHome/jmods/java.base.jmod")
    }
    Invoke-Checked "$jdk/jar.exe" @("-J-Djava.io.tmpdir=$buildDir", 'cf', $lambdaStubs, '-C', "$jdkClasses/classes", 'java/lang/invoke')
}
$appJava = @(Get-ChildItem -LiteralPath "$appDir/java" -Recurse -Filter '*.java' | ForEach-Object FullName)
Invoke-Checked "$jdk/javac.exe" (@('-source', '8', '-target', '8', '-encoding', 'UTF-8',
    '-bootclasspath', "$api10;$lambdaStubs", '-classpath', (($libraries + $core) -join ';'), '-d', $classes) + $appJava)

$program = Join-Path $buildDir 'app-classes.jar'
Invoke-Checked "$jdk/jar.exe" @("-J-Djava.io.tmpdir=$buildDir", 'cf', $program, '-C', $classes, '.')
$dex = Join-Path $buildDir 'code.zip'
# Only the legacy copy of OkHttp must be renamed. Its default -keepnames rule
# conflicts with OkHttp 4. merge.py moves the matching resource using R8's map.
$isolated = Join-Path $buildDir 'compat-okhttp.jar'
Copy-Item -LiteralPath $libraries[0] -Destination $isolated -Force
$zip = [IO.Compression.ZipFile]::Open($isolated, [IO.Compression.ZipArchiveMode]::Update)
try { $zip.GetEntry('META-INF/proguard/okhttp3.pro').Delete() } finally { $zip.Dispose() }
$libraries[0] = $isolated
Invoke-Checked "$jdk/java.exe" (@('-Xmx1400m', '-cp', "$tools/lib/d8.jar", 'com.android.tools.r8.R8',
    '--release', '--min-api', '19', '--lib', $api10, '--pg-conf', "$PSScriptRoot/shrink.pro",
    '--pg-map-output', "$buildDir/mapping.txt",
    '--output', $dex, $program, $core) + $libraries)

