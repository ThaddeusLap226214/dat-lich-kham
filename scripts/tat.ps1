# Tắt hệ thống: dừng 12 container (GIỮ dữ liệu, không dùng -v), rồi tắt Docker Desktop để trả RAM cho Windows.
#   -GiuDockerDesktop : chỉ dừng container, để Docker Desktop chạy tiếp
param([switch]$GiuDockerDesktop)
. "$PSScriptRoot\chung.ps1"

if (-not (Test-DockerChay)) {
    Write-Host 'Docker không chạy — không có gì để tắt.'
    exit 0
}

Write-Host 'Đang dừng các container (dữ liệu được giữ trong volume)...'
docker compose stop 2>&1 | Out-Null
Write-Host 'Đã dừng.' -ForegroundColor Green

if (-not $GiuDockerDesktop) {
    Write-Host 'Đang tắt Docker Desktop để trả RAM cho Windows...'
    docker desktop stop *> $null
    if ($?) {
        Write-Host 'Đã tắt Docker Desktop.' -ForegroundColor Green
    } else {
        Write-Host 'Không tắt tự động được: chuột phải biểu tượng Docker ở khay hệ thống → Quit Docker Desktop.' -ForegroundColor Yellow
    }
}
Write-Host 'Bật lại: bấm đúp BAT-DEMO.cmd'
