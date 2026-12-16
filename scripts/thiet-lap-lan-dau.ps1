# Thiết lập lần đầu trên máy mới, hoặc sau khi pull code mới: kiểm điều kiện máy, build LẦN LƯỢT từng service
# (build song song đẩy RAM của Docker lên trần), bật hệ thống, chờ healthy, mở web.
# Chạy lại an toàn: phần không đổi được Docker lấy từ bộ đệm build; KHÔNG xóa dữ liệu.
. "$PSScriptRoot\chung.ps1"

Write-Host '== 1. Kiểm máy' -ForegroundColor Cyan
$goc = (Get-Location).Path
if ($goc -match '[^\x00-\x7F]') {
    Write-Host "  Lưu ý: đường dẫn repo có chữ có dấu ($goc)." -ForegroundColor Yellow
    Write-Host '  Chạy bằng Docker vẫn được; nhưng build Java ngoài Docker (mvnw) sẽ lỗi — nên chuyển repo sang thư mục không dấu, vd D:\SOA\dat-lich-kham.'
}
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    Write-Host '  Chưa cài Docker Desktop: xem docs/00-bat-dau-tu-day.md mục 2.2.' -ForegroundColor Red
    Read-Host 'Enter để đóng'; exit 1
}
$ramGB = [math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB)
Write-Host "  RAM máy: $ramGB GB (cần khoảng 16 GB; hệ thống chạy dùng ~2,5 GB trong Docker)"
if (-not (Test-Path "$env:USERPROFILE\.wslconfig")) {
    Write-Host '  Chưa có giới hạn RAM cho Docker (%USERPROFILE%\.wslconfig) — nên đặt theo docs/00-bat-dau-tu-day.md mục 2.3.' -ForegroundColor Yellow
}
if (-not (Start-DockerNeuCan)) { Read-Host 'Enter để đóng'; exit 1 }

$dangChay = @(docker compose ps -q).Count
if ($dangChay -eq 0) {
    $cong = 4200, 8080, 8180, 8761, 8025, 15672, 3307
    $conBan = Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $cong -contains $_.LocalPort }
    foreach ($c in $conBan) {
        $ten = (Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue).ProcessName
        if ($ten -notmatch 'docker|wslrelay|vpnkit') {
            Write-Host "  Cổng $($c.LocalPort) đang bị '$ten' chiếm — tắt chương trình đó trước (docs/00 mục 6.6)." -ForegroundColor Yellow
        }
    }
}

Write-Host '== 2. Build lần lượt từng service (lần đầu vài phút + tải image nền 1–2 GB)' -ForegroundColor Cyan
$ds = @(Get-ServiceTuBuild)
$i = 0
foreach ($s in $ds) {
    $i++
    Write-Host "  [$i/$($ds.Count)] $s ..."
    docker compose build -q $s
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  Build $s lỗi. Xem thông báo ở trên; chạy lại: docker compose build $s" -ForegroundColor Red
        Read-Host 'Enter để đóng'; exit 1
    }
    # Xả bộ đệm file của máy ảo Docker sau mỗi lần build (không làm mất gì)
    wsl -d docker-desktop sh -c 'sync; echo 3 > /proc/sys/vm/drop_caches' *> $null
}

Write-Host '== 3. Bật hệ thống (lần đầu Keycloak mất khoảng 1,5 phút để nạp tài khoản)' -ForegroundColor Cyan
docker compose up -d 2>&1 | Out-Null
if (Wait-Healthy 480) {
    Write-Host 'Xong. Từ lần sau bật bằng BAT-DEMO.cmd, tắt bằng TAT.cmd.' -ForegroundColor Green
    Start-Process $WEB_URL
}
Show-DiaChi
Write-Host ''
Write-Host 'Lưu ý: PR có ghi "cần chạy docker compose down -v" (đổi cấu trúc bảng) thì phải chạy lệnh đó trước — lệnh XÓA dữ liệu thử trên máy, dữ liệu mẫu nạp lại.'
Read-Host 'Enter để đóng cửa sổ này (hệ thống vẫn chạy)'
