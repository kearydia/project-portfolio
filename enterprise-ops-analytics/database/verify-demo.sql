-- 只读检查。导入后首次启动前，预期 departments=2, employees=4, customers=3, products=3, sales_platforms=2, sales_orders=9, sales_order_items=15, performance_appeals=1，users=0，operation_logs=0。
-- 预期已完成 6 笔，有效金额 2644.50 元，DEMO-SO-006 金额 403.50 元。
SELECT DATABASE() AS course_schema;
SELECT 'departments' AS table_name, COUNT(*) AS row_count FROM departments
UNION ALL SELECT 'employees', COUNT(*) FROM employees
UNION ALL SELECT 'customers', COUNT(*) FROM customers
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'sales_platforms', COUNT(*) FROM sales_platforms
UNION ALL SELECT 'sales_orders', COUNT(*) FROM sales_orders
UNION ALL SELECT 'sales_order_items', COUNT(*) FROM sales_order_items
UNION ALL SELECT 'performance_appeals', COUNT(*) FROM performance_appeals
UNION ALL SELECT 'users', COUNT(*) FROM users
UNION ALL SELECT 'operation_logs', COUNT(*) FROM operation_logs;
SELECT status, COUNT(*) AS orders, SUM(total_amount) AS status_amount
FROM sales_orders WHERE order_no LIKE 'DEMO-SO-%' GROUP BY status ORDER BY status;
SELECT COUNT(*) AS completed_orders, COALESCE(SUM(total_amount), 0) AS effective_amount
FROM sales_orders WHERE order_no LIKE 'DEMO-SO-%' AND status = 'COMPLETED';
SELECT o.order_no, o.total_amount, COALESCE(SUM(i.line_amount), 0) AS from_details
FROM sales_orders o LEFT JOIN sales_order_items i ON i.order_id = o.id
WHERE o.order_no LIKE 'DEMO-SO-%'
GROUP BY o.id, o.order_no, o.total_amount
HAVING COUNT(i.id) = 0 OR o.total_amount <> COALESCE(SUM(i.line_amount), 0);
-- 上一条对账预期返回 0 行。
