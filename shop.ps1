# Run from PowerShell. Ctrl+C stops only the application processes.
[CmdletBinding()]
param(
    [ValidateSet("start","verify","bench","stop","pack")]
    [string]$Action = "start",
    [switch]$Ai,
    [switch]$Nacos,
    [switch]$Standard,
    [switch]$Desktop,
    [switch]$Compact
)

$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot
if ($Compact -and $Standard) { throw "Choose either -Compact or -Standard." }

function Invoke-ShopCommand {
    param([string]$Exe, [string[]]$Options)
    & $Exe @Options
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed (exit $LASTEXITCODE)" }
}

$compose = @("compose","-f","infra/compose.yaml")
if ($Action -eq "stop") {
    Invoke-ShopCommand "docker" ($compose + @("--profile","ai","stop","-t","75"))
    return
}
if ($Ai) { $compose += @("--profile","ai") }
if (!$env:JAVA_HOME -and (Test-Path "C:\Program Files\Java\jdk-17\bin\java.exe")) {
    $env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
}
if (!$env:JAVA_HOME) { throw "Set JAVA_HOME to a JDK 17 installation." }

$build = if (Get-Command mvn.cmd -ErrorAction SilentlyContinue) { "mvn.cmd" } else { ".\backend\mvnw.cmd" }
if ($Action -eq "pack") {
    Invoke-ShopCommand $build @("-f","backend/pom.xml","package")
    Invoke-ShopCommand "python" @("tools/bundle.py")
    return
}
Invoke-ShopCommand "docker" ($compose + @("up","-d","--wait"))
$rebuild = !$Desktop
if ($Desktop) {
    $modules = Get-ChildItem backend/shop-* -Directory
    $jars = @($modules | ForEach-Object { Get-ChildItem "$($_.FullName)/target/shop-*.jar" -ErrorAction SilentlyContinue })
    $oldest = $jars | Sort-Object LastWriteTimeUtc | Select-Object -First 1
    $inputs = @(Get-Item backend/pom.xml)
    foreach ($module in $modules) {
        $inputs += Get-Item "$($module.FullName)/pom.xml"
        $inputs += Get-ChildItem "$($module.FullName)/src" -Recurse
    }
    $rebuild = $jars.Count -ne $modules.Count -or ($inputs.LastWriteTimeUtc -gt $oldest.LastWriteTimeUtc).Count -gt 0
}
if ($rebuild) {
    Invoke-ShopCommand $build @("-f","backend/pom.xml","package")
}
$python = "python"
$run = @("tools/run.py")
if ($Desktop) { $run += "--desktop" }
if ($Compact) { $run += "--compact" } elseif (!$Standard) { $run += "--lean" }
if ($Nacos) { $run += "--nacos" }
if ($Ai) {
    $python = ".\assistant\.venv\Scripts\python.exe"
    if (!(Test-Path -LiteralPath $python)) {
        Invoke-ShopCommand "python" @("-m","venv","assistant/.venv")
    }
    $installed = "assistant/.venv/shop-requirements.sha256"
    $hash = & $python -c "import hashlib,pathlib; print(hashlib.sha256(pathlib.Path('assistant/requirements.txt').read_bytes()).hexdigest())"
    if ($LASTEXITCODE) { throw "Cannot read assistant requirements." }
    if (!$Desktop -or !(Test-Path $installed) -or (Get-Content $installed) -ne $hash) {
        Invoke-ShopCommand $python @("-m","pip","install","-r","assistant/requirements.txt")
        Set-Content -Path $installed -Value $hash -Encoding ascii
    }
    $run += "--ai"
}
if ($Action -eq "bench") {
    $run += "--bench"
} else {
    if (!(Test-Path "shop-web/node_modules/vite/bin/vite.js")) {
        Invoke-ShopCommand "npm.cmd" @("--prefix","shop-web","ci")
    }
    $run += "--web"
}
if ($Action -eq "verify") {
    Invoke-ShopCommand "python" @("-m","unittest","discover","-s","tools")
    Invoke-ShopCommand "node" @("--test","tools/frontend-regression.cjs")
    $run += "--verify"
}
Invoke-ShopCommand $python $run
