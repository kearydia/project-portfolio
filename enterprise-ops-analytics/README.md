# 企业运营数据分析系统

基于 Vue 3、Spring Boot、MyBatis 和 MySQL 的 Java Web 课程项目。系统覆盖订单录入、批量导入、经营分析和报表导出，首页预览使用模拟数据。

![经营数据概览，模拟数据](docs/images/dashboard.png)

## 功能

- **销售订单**：管理客户与商品档案，创建含多个商品的订单，按日期、部门、经办人、销售平台和订单状态筛选。支持 Excel 导入与导出。
- **经营分析**：自动统计有效销售额、订单笔数、月度趋势、客户排行和员工业绩。经营分析页支持按日期筛选和下钻查看订单。
- **角色与审计**：按老板、经理和业务员角色划分操作权限与数据范围，记录操作日志，支持业绩申诉审核。
- **经营研判**：本地规则计算月度环比、平台贡献和客户集中度等指标。可选配置火山方舟接口，让模型生成文字研判。

[查看销售订单界面](docs/images/orders.png) · [数据库与模拟数据配置](database/README.md) · [接口契约](docs/当前接口契约.md)

## 本地运行

环境需要 JDK 17 或更高版本、Maven、Node.js 20.19+ 或 22.12+，以及本机 MySQL 8.0。

1. 按 [数据库说明](database/README.md) 创建独立的课程库。示例库名为 `enterprise_ops_course_20261123_s1_1205`。导入 `database/schema.sql` 后，可以再导入 `database/demo-business-data.sql` 体验虚构订单。
2. 在仓库根目录用 PowerShell 构建前后端。

   ```powershell
   Set-Location frontend
   npm ci
   npm run build
   Set-Location ../backend
   mvn -s .mvn/settings.xml -B -ntp package
   Set-Location ..
   ```

3. 首次启动时初始化网页管理员。启动脚本会分别提示输入数据库口令和你为网页账号设置的口令。将 `root` 换成有权访问该课程库的本机 MySQL 用户。

   ```powershell
   .\tools\Start-CourseApplication.ps1 -DbUser root -Schema enterprise_ops_course_20261123_s1_1205 -InitializeAdmin -AdminUsername course-admin
   ```

4. 在浏览器打开 [本机应用](http://127.0.0.1:8080/)。后续启动时执行同一条命令，去掉 `-InitializeAdmin` 和 `-AdminUsername` 两个参数。

可在本机环境变量中配置 `ARK_API_KEY`、`ARK_MODEL` 和 `ARK_BASE_URL` 后启动应用，以启用可选的模型研判。模型输入来自系统生成的经营指标摘要。未配置时，页面仍可使用本地指标与规则提示。

## 目录

| 目录 | 内容 |
| --- | --- |
| `frontend/` | Vue 3 页面与 ECharts 图表 |
| `backend/` | Spring Boot API、MyBatis 查询和测试 |
| `database/` | MySQL 表结构、虚构业务数据和核对脚本 |
| `tools/` | 本地启动与联调检查 |
| `docs/` | 接口说明、界面截图 |
