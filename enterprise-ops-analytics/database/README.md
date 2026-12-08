# 课程数据库

本目录使用 MySQL 8.0。schema.sql 定义当前全部 10 张 InnoDB 数据表，外键保护订单历史，金额使用 DECIMAL。demo-business-data.sql 只填全新课程库中的虚构业务数据。verify-demo.sql 提供只读统计和逐笔金额核对。

## 新建练习库

1. 用你的账号登录本机 MySQL，执行下面的同名检查。示例中的 1205 可换成其他数字。
2. 数量为 0 且确定名称属于本次练习时，再执行 CREATE DATABASE。如果存在同名库，换一个数字后缀重新检查。用客户端明确选中自己新建的库。
3. 按顺序执行 schema.sql、demo-business-data.sql、verify-demo.sql。第二个脚本是可选的。推荐在图形客户端分别打开 SQL 文件后执行。mysql 客户端可在选中正确库后用 source 命令从本目录加载文件。打开前确认文件采用 UTF-8，连接字符集采用 utf8mb4。
4. INSERT 演示数据要求 10 张表为空，先导演示数据，再初始化网页管理员。使用一条连接执行完整脚本，遇到 SQL 错误停止执行并回滚。校验结果正确后再启动 JAR。

~~~sql
SELECT COUNT(*) AS exact_name_matches
FROM information_schema.SCHEMATA
WHERE BINARY SCHEMA_NAME = 'enterprise_ops_course_20261123_s1_1205';

CREATE DATABASE enterprise_ops_course_20261123_s1_1205
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE enterprise_ops_course_20261123_s1_1205;
SELECT DATABASE();
~~~

上面的检查、建库和选库分步执行。库名只支持 enterprise_ops_course_20261123_s1 或其数字后缀。应用连接 localhost 的 TCP 3306。

## 文件用途

| 文件 | 用途 |
|---|---|
| schema.sql | 新库使用的完整结构 |
| demo-business-data.sql | 两部门、四员工、客户、商品、平台、跨月多状态订单和一条待处理申诉 |
| verify-demo.sql | 导入后、管理员初始化前核对数量、有效销售额和明细对账 |
| migration-3-roles.sql | 旧版课程库升为三角色的历史脚本 |
| migration-4-platforms-appeals.sql | 旧版课程库加平台、订单状态与申诉的历史脚本 |

历史迁移供阅读与追溯，在按当前 schema.sql 新建的库中无需执行。虚构数据脚本使用明确的课程演示标记以及相对于导入时当前月的订单日期。账号表和原始操作日志为空，课程报告内的预览数字来自独立视觉夹具，与这套 SQL 练习数据量不同。
