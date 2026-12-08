[CmdletBinding()]
param(
    [ValidateSet('Arm64','Legacy32','All')]
    [string] $Architecture = 'All',
    [string] $OutputDirectory = (Join-Path $PSScriptRoot 'bin-android'),
    [string] $StageRoot = (Join-Path $env:USERPROFILE 'srb2a170'),
    [string] $GameDataDirectory,
    [switch] $Offline
)
$ErrorActionPreference = 'Stop'

$engine = $PSScriptRoot
if (!$env:JAVA_HOME) {
    $java = Join-Path $env:LOCALAPPDATA 'Programs/Microsoft/jdk-17.0.10.7-hotspot'
    if (Test-Path -LiteralPath "$java/bin/java.exe") { $env:JAVA_HOME = $java }
}
if (!$env:ANDROID_HOME) {
    $candidates = @($env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA/Android/Sdk")
    $candidates += Get-ChildItem -Directory -LiteralPath "$env:LOCALAPPDATA/Packages" -Filter 'OpenAI.Codex_*' -ErrorAction SilentlyContinue |
        ForEach-Object { Join-Path $_.FullName 'LocalCache/Local/Android/Sdk' }
    $env:ANDROID_HOME = $candidates | Where-Object {
        $_ -and (Test-Path -LiteralPath "$_/ndk/28.0.13004108")
    } | Select-Object -First 1
}
if (!$env:ANDROID_HOME) { throw 'Set ANDROID_HOME to an SDK with NDK 28.0.13004108 and Platform 36.' }
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

$stage = [IO.Path]::GetFullPath($StageRoot)
$project = Join-Path $stage 'android'
$jni = Join-Path $project 'app/jni'
New-Item -ItemType Directory -Force -Path $stage,$OutputDirectory | Out-Null

function Copy-BuildTree($Source, $Target) {
    & robocopy.exe $Source $Target /E /MT:8 /XD build .cxx .gradle /NFL /NDL /NJH /NJS /NP
    if ($LASTEXITCODE -ge 8) { throw "Could not stage $Source." }
}

Copy-BuildTree (Join-Path $PSScriptRoot 'android') $project
if ($GameDataDirectory) {
    $assets = Join-Path $project 'app/src/main/assets'
    foreach ($file in @('srb2.pk3', 'zones.pk3', 'characters.pk3', 'music.pk3')) {
        Copy-Item -LiteralPath (Join-Path $GameDataDirectory $file) -Destination $assets -Force
    }
}
Copy-BuildTree (Join-Path $engine 'src') (Join-Path $stage 'src')
Copy-BuildTree (Join-Path $engine 'libs/miniupnpc') (Join-Path $stage 'libs/miniupnpc')
Copy-Item -LiteralPath "$engine/comptime.bat","$engine/comptime.sh" -Destination $stage

foreach ($archive in @(
    @{Name='SDL3-3.4.22.aar'; Path='core'},
    @{Name='SDL3_mixer-3.2.6.aar'; Path='mixer'}
)) {
    $target = Join-Path $jni 'SDL'
    $target = Join-Path $target $archive.Path
    New-Item -ItemType Directory -Force -Path $target | Out-Null
    & tar.exe -xf (Join-Path $PSScriptRoot "Dependencies/$($archive.Name)") -C $target
    if ($LASTEXITCODE -ne 0) { throw "Could not extract $($archive.Name)." }
}

$targets = @(
    @{Name='Arm64'; Tag='arm64'; Abi='arm64-v8a'},
    @{Name='Legacy32'; Tag='legacy32'; Abi='armeabi-v7a'}
) | Where-Object { $Architecture -eq 'All' -or $_.Name -eq $Architecture }

Push-Location $project
try {
    foreach ($target in $targets) {
        $args = @('assembleGameFullRelease', "-PtargetAbi=$($target.Abi)", '--console', 'plain', '--max-workers', '5')
        if ($Offline) { $args += '--offline' }
        & "$project/gradlew.bat" @args
        if ($LASTEXITCODE -ne 0) { throw "Android build failed for $($target.Abi)." }
        $apk = Join-Path $project "app/build/outputs/apk/gameFull/release/srb2-optimized-android-$($target.Tag)-v170-gameFull-release.apk"
        $destination = Join-Path $OutputDirectory "SRB2-Android-$($target.Tag)-full.apk"
        Copy-Item -LiteralPath $apk -Destination $destination -Force
        $meta = & "$env:ANDROID_HOME/build-tools/35.0.0/aapt.exe" dump badging $destination
        if ($LASTEXITCODE -ne 0 -or !($meta -match "name='org.srb2.optimized' versionCode='510170'") -or
            !($meta -match "native-code: '$($target.Abi)'")) { throw "Unexpected APK identity: $destination" }
        & "$env:ANDROID_HOME/build-tools/35.0.0/apksigner.bat" verify $destination
        if ($LASTEXITCODE -ne 0) { throw "Signature verification failed: $destination" }
    }
} finally {
    Pop-Location
}

