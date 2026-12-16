# Bật hệ thống (các lần sau lần đầu): mở Docker Desktop nếu chưa chạy, bật 12 container, chờ healthy, mở web.
# Không build lại code, không xóa dữ liệu. Lần đầu hoặc vừa pull code mới: dùng THIET-LAP-LAN-DAU.cmd.
. "$PSScriptRoot\chung.ps1"

if (-not (Start-DockerNeuCan)) { Read-Host 'Enter để đóng'; exit 1 }

$thieu = @(Get-ServiceTuBuild | Where-Object {
    docker image inspect "dat-lich-kham/$_" *> $null
    -not $?
})
if ($thieu.Count -gt 0) {
    Write-Host "Chưa có image của: $($thieu -join ', ')" -ForegroundColor Yellow
    Write-Host 'Máy này chưa thiết lập lần đầu: bấm đúp THIET-LAP-LAN-DAU.cmd (build lần lượt từng service, đỡ tốn RAM).'
    Read-Host 'Enter để đóng'; exit 1
}

Write-Host 'Đang bật các container...'
docker compose up -d 2>&1 | Out-Null
if (Wait-Healthy 300) {
    Write-Host 'Sẵn sàng.' -ForegroundColor Green
    Start-Process $WEB_URL
}
Show-DiaChi
Read-Host 'Enter để đóng cửa sổ này (hệ thống vẫn chạy)'
