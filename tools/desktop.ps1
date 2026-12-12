[CmdletBinding()]
param([ValidateSet("start","stop")][string]$Action = "start")

$ErrorActionPreference = "Stop"
$env:PYTHONUTF8 = "1"
$root = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $root
$state = Join-Path $root ".run"
[IO.Directory]::CreateDirectory($state) | Out-Null
$lockPath = Join-Path $state "desktop.lock"
$stop = Join-Path $state "stop.request"
$ready = Join-Path $state "desktop.ready"

function Open-ShopLock {
    try {
        return [IO.File]::Open($lockPath, "OpenOrCreate", "ReadWrite", "None")
    } catch [IO.IOException] {
        if (($_.Exception.HResult -band 65535) -ne 32) { throw }
        return $null
    }
}

function Test-ShopDocker {
    $ErrorActionPreference = "Continue"
    docker info --format "{{.ServerVersion}}" *> $null
    return $LASTEXITCODE -eq 0
}

function Wait-ShopDocker {
    if (Test-ShopDocker) { return }
    Write-Host "正在唤起 Docker Desktop，请等待引擎就绪…"
    $desktop = Join-Path $env:ProgramFiles "Docker\Docker\Docker Desktop.exe"
    if (!(Test-Path -LiteralPath $desktop)) { throw "请安装并启动 Docker Desktop。" }
    if (!(Get-Process -Name "Docker Desktop" -ErrorAction SilentlyContinue)) {
        Start-Process -FilePath $desktop -WindowStyle Hidden
    }
    $deadline = (Get-Date).AddMinutes(3)
    while ((Get-Date) -lt $deadline) {
        if (Test-Path $stop) { return }
        Start-Sleep -Seconds 3
        if (Test-ShopDocker) { return }
    }
    throw "Docker 启动超时，请检查 Docker Desktop 后重试。"
}

function Build-ShopMini {
    $app = "ecommerce-mini-program"
    $entry = "$app/dist/build/mp-weixin/app.json"
    if (Test-Path $entry) {
        $built = (Get-Item $entry).LastWriteTimeUtc
        $inputs = @(Get-ChildItem "$app/src" -Recurse) + @(Get-Item "$app/package*.json","$app/vite.config.js")
        if (!($inputs.LastWriteTimeUtc -gt $built)) { return }
    }
    if (!(Test-Path "$app/node_modules/.bin/uni.cmd")) {
        npm.cmd --prefix $app ci
        if ($LASTEXITCODE) { throw "小程序依赖安装失败" }
    }
    npm.cmd --prefix $app run build:mp-weixin
    if ($LASTEXITCODE) { throw "小程序构建失败" }
}

$lease = Open-ShopLock
if (!$lease) {
    if ($Action -eq "start") {
        if ((Test-Path $ready) -and !(Test-Path $stop)) {
            $port = [int](Get-Content -LiteralPath $ready -Raw)
            if ($port -lt 1 -or $port -gt 65535) { throw "后台端口无效，请重新启动。" }
            $url = "http://127.0.0.1:$port/"
            Write-Host "拾单已运行 $url"
            if (!$env:SHOP_NO_BROWSER) { Start-Process -FilePath $url }
        } else {
            Write-Host "拾单正在启动或停止，请查看原窗口。"
            Start-Sleep -Seconds 2
        }
        exit 0
    }
    Write-Host "正在停止拾单，请稍候…"
    [IO.File]::WriteAllText($stop, "stop")
    $deadline = (Get-Date).AddMinutes(3)
    while (!$lease -and (Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 500
        $lease = Open-ShopLock
    }
    if (!$lease) { throw "仍在等待启动窗口退出，请查看原窗口。" }
}

try {
    if ($Action -eq "stop") {
        if (Test-ShopDocker) { & .\shop.ps1 stop }
        Write-Host "拾单已停止，数据库已保留。"
        exit 0
    }
    foreach ($marker in @($stop,$ready)) {
        if (Test-Path -LiteralPath $marker) { Remove-Item -LiteralPath $marker }
    }
    Write-Host "拾单   |   电商订单微服务" -ForegroundColor Green
    Write-Host "[1/3] 检查本机环境和 Docker"
    foreach ($cmd in @("docker.exe","node.exe","npm.cmd","python.exe")) {
        if (!(Get-Command $cmd -ErrorAction SilentlyContinue)) { throw "缺少 $cmd，请按 README 安装。" }
    }
    Wait-ShopDocker
    if (Test-Path $stop) { exit 0 }
    Write-Host "[2/3] 检查微信小程序"
    try { Build-ShopMini } catch { Write-Warning "$_，继续启动网页后台。" }
    if (Test-Path $stop) { exit 0 }
    Write-Host "小程序导入目录：$root\ecommerce-mini-program\dist\build\mp-weixin"
    $ai = (Test-Path assistant/.env) -and ($env:SHOP_SKIP_AI -ne "1")
    Write-Host "[3/3] 启动中间件、微服务和商家后台（客服启用：$ai）"
    & .\shop.ps1 start -Desktop -Ai:$ai
} catch {
    Write-Host "操作失败：$_" -ForegroundColor Red
    Write-Host "日志目录：$state"
    exit 1
} finally {
    $lease.Dispose()
}
