# Script biên dịch và chạy Client mô phỏng 4 cảm biến kho lạnh (hoặc truyền tham số tùy chỉnh)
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
$clientDir = Join-Path $root 'client'
$outDir = Join-Path $clientDir 'out'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

Write-Host "[Build] Đang biên dịch SensorClientSim..."
& (Join-Path $javaBin 'javac.exe') -encoding UTF-8 -d $outDir (Join-Path $clientDir 'src\SensorClientSim.java')

if ($args.Count -eq 0) {
    Write-Host "[Run] Khởi chạy chế độ demo 4 cảm biến..."
    & (Join-Path $javaBin 'java.exe') '-Dfile.encoding=UTF-8' -cp $outDir SensorClientSim --host 127.0.0.1 --port 5050 --mode demo
} else {
    & (Join-Path $javaBin 'java.exe') '-Dfile.encoding=UTF-8' -cp $outDir SensorClientSim @args
}
