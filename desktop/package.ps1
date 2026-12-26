# Windows x64 portable app image. Use -SkipBuild after installDist and buildNodeAssets.
[CmdletBinding()]
param([switch]$SkipBuild, [ValidatePattern('^windows-x64(-[a-z0-9]+)*$')][string]$OutputFolder = 'windows-x64')
$ErrorActionPreference = 'Stop'

function Find-NocturnJdk {
    $candidates = @($env:JAVA_HOME)
    $tool = Get-Command jpackage.exe -ErrorAction SilentlyContinue
    if ($tool) { $candidates += Split-Path (Split-Path $tool.Source) }
    $candidates += Get-Item -Path @(
        "$env:ProgramFiles\Eclipse Adoptium\jdk-21*"
        "$env:ProgramFiles\Java\jdk-21*"
        "$env:ProgramFiles\Microsoft\jdk-21*"
        "$env:LOCALAPPDATA\Programs\Eclipse Adoptium\jdk-21*"
    ) -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -ExpandProperty FullName
    foreach ($candidate in $candidates) {
        if (!$candidate -or !(Test-Path -LiteralPath "$candidate\bin\jpackage.exe")) { continue }
        $release = Get-Content -LiteralPath "$candidate\release"
        if ($release -match '^JAVA_VERSION="21[."]' -and $release -match '^OS_ARCH="(x86_64|amd64)"') {
            return $candidate
        }
    }
    throw 'Set JAVA_HOME to an x64 Windows JDK 21 with jpackage.'
}

function New-NocturnIcon([string]$Destination) {
    # Reuse the Android launcher paths, framed for Windows rather than the adaptive icon inset.
    Add-Type -AssemblyName WindowsBase,PresentationCore
    [xml]$xml = Get-Content -Raw -LiteralPath "$root\app\src\main\res\drawable\ic_launcher_foreground.xml" -Encoding UTF8
    $night = [System.Windows.Media.BrushConverter]::new().ConvertFromString('#100D14')
    $coral = [System.Windows.Media.BrushConverter]::new().ConvertFromString('#FFB4A8')
    $visual = [System.Windows.Media.DrawingVisual]::new()
    $drawing = $visual.RenderOpen()
    $drawing.DrawRoundedRectangle($night, $null, [System.Windows.Rect]::new(0, 0, 256, 256), 65, 65)
    $drawing.PushTransform([System.Windows.Media.MatrixTransform]::new(4, 0, 0, 4, -88, -88))
    foreach ($path in $xml.vector.path) {
        $geometry = [System.Windows.Media.Geometry]::Parse($path.pathData)
        $pen = [System.Windows.Media.Pen]::new($coral, [double]$path.strokeWidth)
        $pen.StartLineCap = $pen.EndLineCap = $pen.LineJoin = 'Round'
        $fill = if ($path.fillColor) { $coral }
        $drawing.DrawGeometry($fill, $pen, $geometry)
    }
    $drawing.Close()
    $bitmap = [System.Windows.Media.Imaging.RenderTargetBitmap]::new(256, 256, 96, 96, [System.Windows.Media.PixelFormats]::Pbgra32)
    $bitmap.Render($visual)
    $png = [System.Windows.Media.Imaging.PngBitmapEncoder]::new()
    $png.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($bitmap))
    $data = [System.IO.MemoryStream]::new()
    $png.Save($data)
    $writer = [System.IO.BinaryWriter]::new([System.IO.File]::Create($Destination))
    try {
        # ICO directory, one 256px 32-bit PNG frame.
        $writer.Write([byte[]](0,0,1,0,1,0, 0,0,0,0,1,0,32,0))
        $writer.Write([int]$data.Length)
        $writer.Write([int]22)
        $writer.Write($data.ToArray())
    } finally {
        $writer.Dispose()
        $data.Dispose()
    }
}

function Copy-SkikoRuntime([string]$Source, [string]$Destination) {
    # Load directly from the portable image. The shared ~/.skiko cache can be read-only.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archives = @(Get-ChildItem -LiteralPath $Source -Filter 'skiko-awt-runtime-*.jar' -File)
    if ($archives.Count -ne 1) { throw 'Expected exactly one Skiko runtime JAR.' }
    $archive = [System.IO.Compression.ZipFile]::OpenRead($archives[0].FullName)
    try {
        [System.IO.Directory]::CreateDirectory($Destination) | Out-Null
        foreach ($name in @('skiko-windows-x64.dll', 'icudtl.dat')) {
            $entry = $archive.GetEntry($name)
            if (!$entry) { throw "Missing $name in $($archives[0].Name)." }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $Destination $name))
        }
    } finally {
        $archive.Dispose()
    }
}

function Copy-NodeLicense([string]$Destination) {
    $license = Join-Path (Split-Path $node) 'LICENSE'
    if (Test-Path -LiteralPath $license -PathType Leaf) {
        Copy-Item -LiteralPath $license -Destination $Destination
    } elseif (& $node --help | Select-String -SimpleMatch '--license' -Quiet) {
        & $node --license | Set-Content -LiteralPath $Destination -Encoding UTF8
    } else {
        # The Windows MSI may ship only node.exe. Cache the matching upstream license.
        $cached = "$build\node-$nodeVersion-LICENSE.txt"
        $url = "https://raw.githubusercontent.com/nodejs/node/$nodeVersion/LICENSE"
        if (!(Test-Path -LiteralPath $cached)) {
            try {
                $notice = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 15
                [System.IO.File]::WriteAllBytes($cached, $notice.RawContentStream.ToArray())
            } catch {
                Write-Warning "Node license unavailable. Include $url before redistribution."
                Set-Content -LiteralPath $Destination -Value $url -Encoding UTF8
                return
            }
        }
        Copy-Item -LiteralPath $cached -Destination $Destination
    }
}

$root = Split-Path $PSScriptRoot
$version = (Get-Content -LiteralPath "$root\app\version.properties" -Raw | ConvertFrom-StringData).versionName
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid app version.' }
$build = Join-Path $PSScriptRoot 'build'
$lib = Join-Path $build 'install\desktop\lib'
$assets = Join-Path $root 'local-api-android\build\generated\nodeAssets\nocturn-local-api'
$windows = Join-Path $build $OutputFolder
$image = Join-Path $windows 'Nocturn'
$jdk = Find-NocturnJdk
$node = (Get-Command node.exe).Source
$nodeVersion = & $node -p "process.arch === 'x64' ? process.version : ''"
if ($nodeVersion -notmatch '^v(\d+)\.\d+\.\d+$' -or [int]$Matches[1] -lt 18) {
    throw 'Add an x64 Node.js 18+ installation to PATH.'
}

if (!$SkipBuild) {
    Push-Location -LiteralPath $root
    try {
        & .\gradlew.bat "-Dorg.gradle.java.home=$jdk" :desktop:installDist :local-api-android:buildNodeAssets
        if ($LASTEXITCODE -ne 0) { throw 'Desktop build failed.' }
    } finally {
        Pop-Location
    }
}

foreach ($directory in @($build, $windows, $image)) {
    if (Test-Path -LiteralPath $directory) {
        $entry = Get-Item -LiteralPath $directory
        if (!$entry.PSIsContainer -or $entry.Attributes -band [System.IO.FileAttributes]::ReparsePoint) {
            throw "Expected an ordinary build directory at $directory."
        }
    }
}
New-NocturnIcon "$build\Nocturn.ico"
foreach ($required in @("$lib\desktop.jar", "$assets\main.cjs", "$assets\api\data", "$assets\THIRD_PARTY_NOTICES.txt")) {
    if (!(Test-Path -LiteralPath $required)) { throw "Missing $required. Run package.ps1 without -SkipBuild." }
}

# Keep previous images, including any extra files, until the normal Gradle clean.
if (Test-Path -LiteralPath $image) {
    $resolved = (Resolve-Path -LiteralPath $image).ProviderPath
    if ($resolved -ne "$PSScriptRoot\build\$OutputFolder\Nocturn") { throw 'Unexpected image path.' }
    $backup = 'Nocturn-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
    Rename-Item -LiteralPath $resolved -NewName $backup
    Write-Host "Previous image preserved in $windows\$backup"
}

$arguments = @(
    '--type', 'app-image', '--name', 'Nocturn', '--dest', $windows
    '--input', $lib, '--main-jar', 'desktop.jar', '--main-class', 'dev.nocturn.desktop.WindowsLauncherKt'
    # Keep javaw for the window process. jpackage normally strips all native commands.
    '--jlink-options', '--strip-debug --no-man-pages --no-header-files'
    '--app-version', $version, '--icon', "$build\Nocturn.ico", '--java-options', '-Dfile.encoding=UTF-8'
)
& "$jdk\bin\jpackage.exe" @arguments
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed.' }
if (!(Test-Path -LiteralPath "$image\runtime\bin\javaw.exe" -PathType Leaf)) {
    throw 'Missing bundled javaw.exe.'
}

Copy-SkikoRuntime "$image\app" "$image\app\skiko"
$nodeDir = Join-Path $image 'app\node'
Copy-Item -LiteralPath $assets -Destination $nodeDir -Recurse
Copy-Item -LiteralPath $node -Destination "$nodeDir\node.exe"
Copy-NodeLicense "$nodeDir\NODE-LICENSE.txt"
Copy-Item -LiteralPath "$root\LICENSE" -Destination $image
Write-Host "Ready: $image\Nocturn.exe"
