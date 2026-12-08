-- 课程演示数据。先选中新建课设库并导入 schema.sql。
-- 账号和日志留给网页启动与真实操作生成。
SET @course_share_demo_allowed = 0;
START TRANSACTION;
SET @course_share_demo_allowed = (
  REGEXP_LIKE(COALESCE(DATABASE(), ''), '^enterprise_ops_course_20261123_s1(_[0-9]+)?$', 'c')
  AND NOT EXISTS (SELECT 1 FROM departments LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM employees LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM customers LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM products LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM sales_platforms LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM sales_orders LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM sales_order_items LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM performance_appeals LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM users LIMIT 1)
  AND NOT EXISTS (SELECT 1 FROM operation_logs LIMIT 1)
);

INSERT INTO departments (id,name,enabled)
SELECT d.* FROM (
    SELECT 1 AS c1, '课程演示东区' AS c2, 1 AS c3
    UNION ALL
    SELECT 2, '课程演示西区', 1
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO employees (id,employee_no,name,department_id,status)
SELECT d.* FROM (
    SELECT 1 AS c1, 'DEMO-E01' AS c2, '课程演示东区业务员' AS c3, 1 AS c4, 'ACTIVE' AS c5
    UNION ALL
    SELECT 2, 'DEMO-E02', '课程演示东区负责人', 1, 'ACTIVE'
    UNION ALL
    SELECT 3, 'DEMO-W01', '课程演示西区业务员', 2, 'ACTIVE'
    UNION ALL
    SELECT 4, 'DEMO-W02', '课程演示西区负责人', 2, 'ACTIVE'
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO customers (id,name,owner_id,enabled)
SELECT d.* FROM (
    SELECT 1 AS c1, '课程演示客户甲' AS c2, 1 AS c3, 1 AS c4
    UNION ALL
    SELECT 2, '课程演示客户乙', 3, 1
    UNION ALL
    SELECT 3, '课程演示客户丙', 1, 1
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO products (id,sku,name,unit_price,enabled)
SELECT d.* FROM (
    SELECT 1 AS c1, 'DEMO-129' AS c2, '课程演示产品甲' AS c3, 129.00 AS c4, 1 AS c5
    UNION ALL
    SELECT 2, 'DEMO-485', '课程演示产品乙', 48.50, 1
    UNION ALL
    SELECT 3, 'DEMO-220', '课程演示产品丙', 220.00, 1
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO sales_platforms (id,code,name,kind,enabled)
SELECT d.* FROM (
    SELECT 1 AS c1, 'DEMO-ONLINE' AS c2, '课程演示线上渠道' AS c3, 'MALL' AS c4, 1 AS c5
    UNION ALL
    SELECT 2, 'DEMO-SHOP', '课程演示自营渠道', 'SHOP', 1
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO sales_orders (id,order_no,business_date,customer_id,employee_id,department_id,platform_id,status,total_amount)
SELECT d.* FROM (
    SELECT 1 AS c1, 'DEMO-SO-001' AS c2, DATE_SUB(CURRENT_DATE(), INTERVAL 5 MONTH) AS c3, 1 AS c4, 1 AS c5, 1 AS c6, 1 AS c7, 'COMPLETED' AS c8, 258.00 AS c9
    UNION ALL
    SELECT 2, 'DEMO-SO-002', DATE_SUB(CURRENT_DATE(), INTERVAL 4 MONTH), 2, 3, 2, 2, 'COMPLETED', 226.00
    UNION ALL
    SELECT 3, 'DEMO-SO-003', DATE_SUB(CURRENT_DATE(), INTERVAL 3 MONTH), 3, 1, 1, 1, 'COMPLETED', 537.00
    UNION ALL
    SELECT 4, 'DEMO-SO-004', DATE_SUB(CURRENT_DATE(), INTERVAL 2 MONTH), 2, 3, 2, 2, 'COMPLETED', 736.00
    UNION ALL
    SELECT 5, 'DEMO-SO-005', DATE_SUB(CURRENT_DATE(), INTERVAL 1 MONTH), 3, 1, 1, NULL, 'COMPLETED', 484.00
    UNION ALL
    SELECT 6, 'DEMO-SO-006', DATE_SUB(CURRENT_DATE(), INTERVAL 0 MONTH), 1, 1, 1, 1, 'COMPLETED', 403.50
    UNION ALL
    SELECT 7, 'DEMO-SO-007', DATE_SUB(CURRENT_DATE(), INTERVAL 0 MONTH), 2, 3, 2, 2, 'PENDING', 220.00
    UNION ALL
    SELECT 8, 'DEMO-SO-008', DATE_SUB(CURRENT_DATE(), INTERVAL 0 MONTH), 3, 1, 1, 1, 'RETURNING', 97.00
    UNION ALL
    SELECT 9, 'DEMO-SO-009', DATE_SUB(CURRENT_DATE(), INTERVAL 0 MONTH), 2, 3, 2, 2, 'VOID', 129.00
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO sales_order_items (id,order_id,product_id,display_order,quantity,unit_price,line_amount)
SELECT d.* FROM (
    SELECT 1 AS c1, 1 AS c2, 1 AS c3, 1 AS c4, 2 AS c5, 129.00 AS c6, 258.00 AS c7
    UNION ALL
    SELECT 2, 2, 1, 1, 1, 129.00, 129.00
    UNION ALL
    SELECT 3, 2, 2, 2, 2, 48.50, 97.00
    UNION ALL
    SELECT 4, 3, 3, 1, 2, 220.00, 440.00
    UNION ALL
    SELECT 5, 3, 2, 2, 2, 48.50, 97.00
    UNION ALL
    SELECT 6, 4, 1, 1, 4, 129.00, 516.00
    UNION ALL
    SELECT 7, 4, 3, 2, 1, 220.00, 220.00
    UNION ALL
    SELECT 8, 5, 1, 1, 2, 129.00, 258.00
    UNION ALL
    SELECT 9, 5, 2, 2, 2, 48.50, 97.00
    UNION ALL
    SELECT 10, 5, 1, 3, 1, 129.00, 129.00
    UNION ALL
    SELECT 11, 6, 1, 1, 2, 129.00, 258.00
    UNION ALL
    SELECT 12, 6, 2, 2, 3, 48.50, 145.50
    UNION ALL
    SELECT 13, 7, 3, 1, 1, 220.00, 220.00
    UNION ALL
    SELECT 14, 8, 2, 1, 2, 48.50, 97.00
    UNION ALL
    SELECT 15, 9, 1, 1, 1, 129.00, 129.00
) AS d WHERE @course_share_demo_allowed = 1;

INSERT INTO performance_appeals (id,order_id,employee_id,department_id,reason,expected_amount,status)
SELECT d.* FROM (
    SELECT 1 AS c1, 6 AS c2, 1 AS c3, 1 AS c4, '课程演示：核对订单商品归属和成交金额' AS c5, 403.50 AS c6, 'OPEN' AS c7
) AS d WHERE @course_share_demo_allowed = 1;

COMMIT;
SELECT IF(@course_share_demo_allowed = 1,
  '课程演示数据已提交。执行 verify-demo.sql 核对。',
  '已跳过：需要选中合法命名且全部表为空的新课设库。') AS result;
SET @course_share_demo_allowed = 0;
