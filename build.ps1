[CmdletBinding()]
param (
    [Parameter(Position = 0)]
    [Alias('Type')]
    [ValidateSet('debug', 'release', 'all', 'bump', 'help')]
    [string]$Command = 'debug',

    [Alias('b')]
    [switch]$Bump,
    [switch]$Clean,
    [switch]$Install,
    [string]$Device,
    [switch]$Open
)

$ErrorActionPreference = 'Stop'

if ($Command -eq 'help') {
    @"
Usage: build [debug|release|all|bump|help] [-Clean] [-Install] [-Device SERIAL] [-Open]

  build                  Build debug APKs
  build release          Build signed release APKs
  build all              Build debug and release APKs
  build bump             Advance versionCode and the patch version without building
  build -Install        Build debug and install it over ADB
  build release -Open   Build release and open its output folder

-Device selects the ADB device for -Install.
"@
    exit 0
}

function Find-Jdk21 {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $javac = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($javac) { $candidates += Split-Path (Split-Path $javac.Source) }

    $patterns = @(
        "$env:ProgramFiles\Eclipse Adoptium\jdk-21*"
        "$env:ProgramFiles\Java\jdk-21*"
        "$env:ProgramFiles\Microsoft\jdk-21*"
        "$env:ProgramFiles\Amazon Corretto\jdk21*"
        "$env:ProgramFiles\Android\Android Studio\jbr"
        "$env:LOCALAPPDATA\Programs\Eclipse Adoptium\jdk-21*"
    )
    $candidates += @(Get-Item -Path $patterns -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -ExpandProperty FullName)

    foreach ($candidate in $candidates | Select-Object -Unique) {
        if ((Test-Path -LiteralPath (Join-Path $candidate 'bin\javac.exe')) -and
            (Select-String -LiteralPath (Join-Path $candidate 'release') -Pattern '^JAVA_VERSION="21(?:[."]|$)' -Quiet -ErrorAction SilentlyContinue)) {
            return $candidate
        }
    }
    throw 'Set JAVA_HOME to a JDK 21 installation.'
}

function Get-BuiltApks([string]$Directory) {
    $metadata = Get-Content -Raw -LiteralPath (Join-Path $Directory 'output-metadata.json') | ConvertFrom-Json
    if (-not $metadata.elements) { throw "No APKs listed in $Directory." }
    foreach ($element in $metadata.elements) {
        $apk = Get-Item -LiteralPath (Join-Path $Directory $element.outputFile)
        $abi = $element.filters | Where-Object filterType -eq 'ABI' | Select-Object -ExpandProperty value -First 1
        [pscustomobject]@{ File = $apk; Abi = $abi }
    }
}

function Install-BuiltApk([object[]]$Apks) {
    $adb = Get-Command adb.exe -ErrorAction SilentlyContinue
    if (-not $adb) {
        foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
            if (-not $sdk) { continue }
            $adb = Get-Command (Join-Path $sdk 'platform-tools\adb.exe') -ErrorAction SilentlyContinue
            if ($adb) { break }
        }
    }
    if (-not $adb) { throw 'ADB was not found. Add platform-tools to PATH or set ANDROID_HOME.' }

    $serial = $Device
    if (-not $serial) {
        $serial = $env:ANDROID_SERIAL
    }
    if (-not $serial) {
        $deviceList = & $adb.Source devices
        if ($LASTEXITCODE -ne 0) { throw 'adb devices failed.' }
        $online = @($deviceList | ForEach-Object {
            if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] }
        })
        if ($online.Count -ne 1) {
            throw "Found $($online.Count) online devices. Connect one device or select it with -Device SERIAL."
        }
        $serial = $online[0]
    }

    $abis = & $adb.Source -s $serial shell getprop ro.product.cpu.abilist
    if ($LASTEXITCODE -ne 0) { throw "Could not read Android ABIs from $serial." }
    $apk = $null
    foreach ($abi in ("$abis".Trim() -split ',')) {
        if (-not $abi) { continue }
        $apk = $Apks | Where-Object Abi -eq $abi | Select-Object -First 1
        if ($apk) { break }
    }
    if (-not $apk) {
        $apk = $Apks | Where-Object { -not $_.Abi } | Select-Object -First 1
    }
    if (-not $apk) { throw "No APK matches the ABIs reported by $serial ($abis)." }
    & $adb.Source -s $serial install -r $apk.File.FullName
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

Push-Location -LiteralPath $PSScriptRoot
$originalJavaHome = $env:JAVA_HOME
try {
    $env:JAVA_HOME = Find-Jdk21
    $gradleArgs = @("-Dorg.gradle.java.home=$env:JAVA_HOME")
    if ($Command -eq 'bump') {
        if ($Clean -or $Install -or $Device -or $Open) {
            throw 'Use build bump by itself to advance the version.'
        }
        & .\gradlew.bat @gradleArgs ':app:incrementAppVersion' '-PbumpVersion'
        exit $LASTEXITCODE
    }

    if ($Device -and -not $Install) { throw '-Device requires -Install.' }
    if ($Clean) { $gradleArgs += ':app:clean' }
    if ($Command -ne 'release') { $gradleArgs += ':app:assembleDebug' }
    if ($Command -ne 'debug') { $gradleArgs += ':app:assembleRelease', '--no-configuration-cache' }
    if ($Bump) { $gradleArgs += '-PbumpVersion' }

    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $output = Join-Path $PSScriptRoot 'app\build\outputs\apk'
    $variants = if ($Command -eq 'all') { @('debug', 'release') } else { @($Command) }
    $installApks = @()
    foreach ($variant in $variants) {
        $directory = Join-Path $output $variant
        $apks = @(Get-BuiltApks $directory)
        if ($variant -eq $variants[0]) { $installApks = $apks }
        foreach ($apk in $apks) { Write-Host $apk.File.FullName }
    }

    if ($Open) {
        $directory = if ($Command -eq 'all') { $output } else { Join-Path $output $Command }
        Start-Process explorer.exe -ArgumentList ('"{0}"' -f $directory)
    }
    if ($Install) { Install-BuiltApk $installApks }
} finally {
    $env:JAVA_HOME = $originalJavaHome
    Pop-Location
}
