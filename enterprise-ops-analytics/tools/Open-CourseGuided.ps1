[CmdletBinding()]
param([switch]$WaitForLoginPage,[switch]$WaitForAdmin)

$ErrorActionPreference = 'Stop'
$loginUrl = 'http://127.0.0.1:8080/#/login'
$schema = 'enterprise_ops_course_20261123_s1'
$projectRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).ProviderPath

# 任何异常都留在窗口里显示，避免一闪而过看不到原因。
trap {
    Write-Host ''
    Write-Host ('启动失败：' + $_.Exception.Message) -ForegroundColor Red
    Write-Host '可把上面这段文字截图发给开发同学。' -ForegroundColor Yellow
    Read-Host '按回车关闭窗口'
    exit 1
}

# PowerShell 5.1 的 Invoke-WebRequest 会按 Latin-1 解码中文，这里改用 .NET 请求并按 UTF-8 解码。
function Get-CourseHttp([string]$url,[int]$timeoutSeconds) {
    $request = [System.Net.HttpWebRequest]::Create($url)
    $request.Proxy = $null
    $request.Timeout = $timeoutSeconds * 1000
    $request.ReadWriteTimeout = $timeoutSeconds * 1000
    $request.AllowAutoRedirect = $true
    $response = $request.GetResponse()
    $stream = $null
    $memory = $null
    try {
        $stream = $response.GetResponseStream()
        $memory = New-Object System.IO.MemoryStream
        $stream.CopyTo($memory)
        return [pscustomobject]@{
            StatusCode = [int]$response.StatusCode
            Content = [Text.Encoding]::UTF8.GetString($memory.ToArray())
        }
    } finally {
        if ($memory) { $memory.Dispose() }
        if ($stream) { $stream.Dispose() }
        $response.Close()
    }
}

function Write-CourseLog([string]$message) {
    try {
        $logDir = Join-Path $projectRoot 'ops-data'
        if (-not (Test-Path -LiteralPath $logDir)) { $null = New-Item -ItemType Directory -Path $logDir }
        $line = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' ' + $message
        Add-Content -LiteralPath (Join-Path $logDir 'launcher.log') -Value $line -Encoding UTF8
    } catch {
        # 日志写入失败不影响启动。
    }
}

function Test-CourseWeb {
    try {
        $page = Get-CourseHttp 'http://127.0.0.1:8080/' 2
        if ($page.StatusCode -ne 200) { return $false }
        if ($page.Content -notmatch 'id="app"' -and $page.Content -notmatch '企业运营分析') { return $false }
        $ready = $null
        try { $ready = Get-CourseHttp 'http://127.0.0.1:8080/api/auth/ready' 3 } catch { return $false }
        if ($null -eq $ready) { return $false }
        return $ready.StatusCode -eq 200 -and $ready.Content -match '"code"\s*:\s*"OK"'
    } catch {
        return $false
    }
}

function Get-CourseAccountCount {
    $mysql = (Get-Command mysql.exe -ErrorAction SilentlyContinue).Source
    if (-not $mysql) {
        $mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
    }
    if (-not (Test-Path -LiteralPath $mysql -PathType Leaf)) {
        throw '找不到本机 MySQL 客户端。'
    }
    $sql = "SELECT IF(BINARY DATABASE() = BINARY '$schema', (SELECT COUNT(*) FROM enterprise_ops_course_20261123_s1.users), 'WRONG_SCHEMA');"
    $result = @(& $mysql --no-defaults --login-path=ops-course "--database=$schema" --batch --skip-column-names --skip-reconnect --connect-timeout=3 "--execute=$sql")
    if ($LASTEXITCODE -ne 0 -or $result.Count -ne 1 -or $result[0] -notmatch '^\d+$') {
        throw '无法确认课程账号。请检查本机 MySQL 和 ops-course 登录路径。'
    }
    return [long]$result[0]
}

function Get-CourseMySql {
    $mysql = (Get-Command mysql.exe -ErrorAction SilentlyContinue).Source
    if (-not $mysql) {
        $mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
    }
    if (-not (Test-Path -LiteralPath $mysql -PathType Leaf)) {
        throw '找不到本机 MySQL 客户端。'
    }
    return $mysql
}

# 需要四项结构：三级角色枚举、订单四态+平台列、平台表、申诉表。
function Test-CourseSchemaUpgraded([string]$mysql) {
    $sql = "SELECT (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='$schema' AND TABLE_NAME='users' AND COLUMN_NAME='role' AND COLUMN_TYPE LIKE '%MANAGER%')" +
        " + (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='$schema' AND TABLE_NAME='sales_orders' AND COLUMN_NAME='platform_id')" +
        " + (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='$schema' AND TABLE_NAME='sales_platforms')" +
        " + (SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='$schema' AND TABLE_NAME='performance_appeals');"
    $result = @(& $mysql --no-defaults --login-path=ops-course "--database=$schema" --batch --skip-column-names --connect-timeout=3 "--execute=$sql")
    if ($LASTEXITCODE -ne 0 -or $result.Count -ne 1 -or $result[0] -notmatch '^\d+$') {
        return $false
    }
    return [int]$result[0] -ge 4
}

# 自动升级数据库：先整库备份到 ops-data，再按顺序执行迁移脚本。
function Invoke-CourseMigration([string]$mysql) {
    $root = $projectRoot
    $backupDir = Join-Path $root 'ops-data'
    if (-not (Test-Path -LiteralPath $backupDir)) {
        $null = New-Item -ItemType Directory -Path $backupDir
    }
    $dumpTool = Join-Path (Split-Path -Parent $mysql) 'mysqldump.exe'
    if (Test-Path -LiteralPath $dumpTool -PathType Leaf) {
        $dumpFile = Join-Path $backupDir ('backup-' + $schema + '-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.sql')
        & $dumpTool --no-defaults --login-path=ops-course --default-character-set=utf8mb4 --databases $schema "--result-file=$dumpFile"
        if ($LASTEXITCODE -ne 0) { throw '数据库备份失败，已停止升级。请检查 MySQL 是否运行。' }
        Write-Host "已先备份数据库：$dumpFile" -ForegroundColor DarkGray
    }
    foreach ($file in @('migration-3-roles.sql', 'migration-4-platforms-appeals.sql')) {
        $path = Join-Path $root ('database\' + $file)
        Write-Host "正在升级数据库结构：$file" -ForegroundColor Cyan
        & $mysql --no-defaults --login-path=ops-course "--database=$schema" --default-character-set=utf8mb4 "--execute=source $($path.Replace('\','/'))"
        if ($LASTEXITCODE -ne 0) { throw "数据库升级失败：$file（备份已保留在 ops-data）" }
    }
    Write-Host '数据库升级完成。' -ForegroundColor Green
}

if ($WaitForLoginPage) {
    $opened = $false
    $deadline = [DateTime]::UtcNow.AddMinutes(5)
    $attempt = 0
    Write-CourseLog '监视进程启动，开始等待后端就绪。'
    while ([DateTime]::UtcNow -lt $deadline) {
        $attempt++
        try {
            if ((Test-CourseWeb) -and (-not $WaitForAdmin -or (Get-CourseAccountCount) -gt 0)) {
                Write-CourseLog ('后端已就绪（第 ' + $attempt + ' 次检测），打开登录页。')
                Start-Process -FilePath $loginUrl
                $opened = $true
                break
            }
        } catch {
            Write-CourseLog ('第 ' + $attempt + ' 次检测异常：' + $_.Exception.Message)
        }
        Start-Sleep -Milliseconds 900
    }
    # 兜底：即使 5 分钟内没确认就绪，也把登录页打开，避免用户觉得"没反应"。
    if (-not $opened) {
        Write-CourseLog ('等待 5 分钟仍未确认就绪，按兜底策略打开登录页（共检测 ' + $attempt + ' 次）。')
        Start-Process -FilePath $loginUrl
    }
    exit 0
}

if (Test-CourseWeb) {
    Write-CourseLog '检测到系统已在运行，直接打开登录页。'
    Start-Process -FilePath $loginUrl
    exit 0
}
if (Get-NetTCPConnection -State Listen -LocalPort 8080 -ErrorAction SilentlyContinue) {
    Write-CourseLog '8080 端口被占用但不是可用服务，已停止启动。'
    throw '8080 端口已有服务，但尚未确认是可用的新版课程系统。请关闭旧的课程系统启动窗口后重试。'
}

$initialize = (Get-CourseAccountCount) -eq 0
$mysql = Get-CourseMySql
if (-not (Test-CourseSchemaUpgraded $mysql)) {
    Write-CourseLog '检测到数据库需要升级，开始自动迁移。'
    Write-Host '检测到数据库还是旧版本，先自动升级（订单四态 / 平台对接 / 业绩申诉 / 三级角色）。' -ForegroundColor Yellow
    Invoke-CourseMigration $mysql
}
Write-CourseLog '开始启动后端。'
Write-Host '企业运营系统' -ForegroundColor Cyan
Write-Host '请在这个窗口输入 MySQL 数据库密码。输入时不回显，输完按回车。'
if ($initialize) {
    Write-Host '接着为应用账号 course-admin 设置新密码（至少 10 个字符）。'
} else {
    Write-Host '网页打开后，使用已有的应用账号和应用密码。'
}
Write-Host "后端就绪后会打开登录页：$loginUrl"

$watcherArguments = '-NoLogo -NoProfile -ExecutionPolicy Bypass -File "' + $PSCommandPath + '" -WaitForLoginPage'
if ($initialize) { $watcherArguments += ' -WaitForAdmin' }
$powershell = Join-Path $PSHOME 'powershell.exe'
$watcher = Start-Process -FilePath $powershell -ArgumentList $watcherArguments -WindowStyle Hidden -PassThru
try {
    $launcher = Join-Path $PSScriptRoot 'Start-CourseApplication.ps1'
    if ($initialize) {
        & $launcher -DbUser root -Schema $schema -InitializeAdmin -AdminUsername course-admin
    } else {
        & $launcher -DbUser root -Schema $schema
    }
    exit $LASTEXITCODE
} finally {
    if (-not $watcher.HasExited) { $watcher.Kill() }
    $watcher.Dispose()
}
