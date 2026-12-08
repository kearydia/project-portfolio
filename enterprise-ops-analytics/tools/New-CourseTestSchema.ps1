# Creates only a fresh isolated course test copy. The original is only the connection anchor.
[CmdletBinding()]
param([string]$Schema,[switch]$CreateIsolatedCopy)
$ErrorActionPreference='Stop'
$anchor='enterprise_ops_course_20261123_s1'
if (-not $CreateIsolatedCopy -or $Schema -notmatch '\Aenterprise_ops_course_20261123_s1_[0-9]{6,12}\z') {
    throw '请给出全新数字后缀课程测试库名并显式确认创建。'
}
$mysql=(Get-Command mysql.exe -ErrorAction Stop).Source
$identity=@('--no-defaults','--login-path=ops-course',"--database=$anchor",'--batch','--skip-column-names','--skip-reconnect','--default-character-set=utf8mb4')
$OutputEncoding=[Text.UTF8Encoding]::new($false)
$create=@"
SET @course_check=IF(BINARY DATABASE()=BINARY '$anchor' AND
  (SELECT COUNT(*) FROM INFORMATION_SCHEMA.SCHEMATA WHERE BINARY SCHEMA_NAME=BINARY '$Schema')=0,
  'SELECT ''FRESH_TEST_SCHEMA''','INVALID_COURSE_SCHEMA_GUARD');
PREPARE course_check FROM @course_check;
EXECUTE course_check;
DEALLOCATE PREPARE course_check;
CREATE DATABASE $Schema CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
"@
$create | & $mysql @identity
if ($LASTEXITCODE -ne 0) { throw '未创建全新测试库，请核对名称与授权。' }
$inputPath=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\database\schema.sql')).ProviderPath
$guard=@"
SET @course_check=IF(BINARY DATABASE()=BINARY '$Schema','SELECT ''TEST_SCHEMA_SELECTED''','INVALID_COURSE_SCHEMA_GUARD');
PREPARE course_check FROM @course_check;
EXECUTE course_check;
DEALLOCATE PREPARE course_check;
"@
$import=$guard + [Environment]::NewLine + [IO.File]::ReadAllText($inputPath)
$selected=@('--no-defaults','--login-path=ops-course',"--database=$Schema",'--batch','--skip-column-names','--skip-reconnect','--default-character-set=utf8mb4')
$import | & $mysql @selected
if ($LASTEXITCODE -ne 0) { throw "测试库 DDL 不完整，候选 $Schema 已保留供核查。不要重导或覆盖。" }
Write-Output "已创建并导入独立空白测试库 $Schema 。原课程库未写入。"
