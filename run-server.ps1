# Script biên dịch và chạy Cold Storage Monitoring Server (Swing Dashboard)
$ErrorActionPreference = 'Stop'

function Resolve-JavaBin {
    $cmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($cmd) { return (Split-Path $cmd.Source) }
    $candidates = @(
        'C:\Program Files\Android\Android Studio\jbr\bin',
        'C:\Program Files\Java',
        'C:\Program Files\Eclipse Adoptium',
        'C:\Program Files\Microsoft'
    )
    foreach ($c in $candidates) {
        if (Test-Path "$c\javac.exe") { return $c }
        if (Test-Path $c) {
            $found = Get-ChildItem -Path $c -Filter javac.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($found) { return $found.DirectoryName }
        }
    }
    throw "Không tìm thấy JDK (javac.exe). Vui lòng cài JDK hoặc thêm vào PATH."
}

$javaBin = Resolve-JavaBin
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$serverDir = Join-Path $root 'server'
$outDir = Join-Path $serverDir 'out'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$sources = Get-ChildItem -Path (Join-Path $serverDir 'src') -Filter '*.java' -Recurse | Select-Object -ExpandProperty FullName
Write-Host "[Build] Đang biên dịch Server..."
& (Join-Path $javaBin 'javac.exe') -encoding UTF-8 -d $outDir $sources

Write-Host "[Run] Khởi động Cold Storage Monitoring Server (Swing UI)..."
Push-Location $serverDir
try {
    & (Join-Path $javaBin 'java.exe') '-Dfile.encoding=UTF-8' -cp $outDir ServerMain @args
} finally {
    Pop-Location
}
