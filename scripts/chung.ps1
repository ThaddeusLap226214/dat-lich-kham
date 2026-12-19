# Hàm dùng chung cho thiet-lap-lan-dau.ps1, bat-demo.ps1, tat.ps1 (Windows, PowerShell 5.1)
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
Set-Location (Split-Path $PSScriptRoot -Parent)

$WEB_URL = 'http://localhost:4200'

function Test-DockerChay {
    docker info *> $null
    return $?
}

# Mở Docker Desktop nếu chưa chạy, chờ tối đa 3 phút. Trả $false nếu không mở được
function Start-DockerNeuCan {
    if (Test-DockerChay) { return $true }
    Write-Host 'Đang mở Docker Desktop...'
    docker desktop start *> $null
    if (-not $?) {
        $exe = 'C:\Program Files\Docker\Docker\Docker Desktop.exe'
        if (Test-Path $exe) { Start-Process $exe }
    }
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 3
        if (Test-DockerChay) { Write-Host 'Docker đã sẵn sàng.'; return $true }
    }
    Write-Host 'Docker chưa sẵn sàng sau 3 phút. Mở Docker Desktop bằng tay, chờ "Engine running" rồi chạy lại.' -ForegroundColor Red
    return $false
}

# Các service có phần build (image dat-lich-kham/...): 7 module Java + web
function Get-ServiceTuBuild {
    $cfg = docker compose config --format json | Out-String | ConvertFrom-Json
    return $cfg.services.PSObject.Properties | Where-Object { $_.Value.build } | ForEach-Object { $_.Name }
}

# Chờ mọi container healthy; in tiến độ. Trả $true nếu đủ
function Wait-Healthy([int]$GiayToiDa = 300) {
    $tong = @(docker compose config --services).Count
    $batDau = Get-Date
    $truoc = -1
    while (((Get-Date) - $batDau).TotalSeconds -lt $GiayToiDa) {
        $trangThai = @(docker compose ps --format '{{.Status}}')
        $ok = @($trangThai | Where-Object { $_ -match '\(healthy\)' }).Count
        if ($ok -ne $truoc) { Write-Host ("  {0}/{1} container healthy ({2:N0} giây)" -f $ok, $tong, ((Get-Date) - $batDau).TotalSeconds); $truoc = $ok }
        if ($ok -ge $tong) { return $true }
        Start-Sleep -Seconds 5
    }
    Write-Host 'Chưa đủ container healthy. Xem container nào lỗi:' -ForegroundColor Red
    docker compose ps --format '  {{.Name}}: {{.Status}}' | Where-Object { $_ -notmatch '\(healthy\)' }
    Write-Host '  Xem log: docker compose logs <tên-container>   (tìm dòng ERROR / Caused by)'
    return $false
}

function Show-DiaChi {
    Write-Host ''
    Write-Host 'Địa chỉ:' -ForegroundColor Cyan
    Write-Host "  Web                 $WEB_URL   (tài khoản mẫu: admin, letan, bs.an, benhnhan — mật khẩu riêng từng tài khoản ở docs/02-co-so-du-lieu.md mục 5)"
    Write-Host '  Mailpit (hộp thư)   http://localhost:8025'
    Write-Host '  RabbitMQ            http://localhost:15672   (clinic / clinic_pw)'
    Write-Host '  Eureka              http://localhost:8761'
    Write-Host '  Keycloak quản trị   http://localhost:8180/admin   (admin / admin_pw)'
    Write-Host '  Tắt: bấm đúp TAT.cmd (dữ liệu được giữ)'
}
