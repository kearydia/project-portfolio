-- 三级角色迁移：SALES -> STAFF，ADMIN -> OWNER，新增 MANAGER。
-- 只在已完成备份、确认没有其他客户端写入时执行一次。
-- 执行顺序：先扩容枚举 -> 改写存量值 -> 收紧枚举与约束。

ALTER TABLE users
    MODIFY role ENUM('SALES', 'ADMIN', 'STAFF', 'MANAGER', 'OWNER') NOT NULL;

ALTER TABLE operation_logs
    MODIFY actor_role ENUM('SALES', 'ADMIN', 'STAFF', 'MANAGER', 'OWNER') NOT NULL;

UPDATE users SET role = 'STAFF' WHERE role = 'SALES';
UPDATE users SET role = 'OWNER' WHERE role = 'ADMIN';
UPDATE operation_logs SET actor_role = 'STAFF' WHERE actor_role = 'SALES';
UPDATE operation_logs SET actor_role = 'OWNER' WHERE actor_role = 'ADMIN';

ALTER TABLE users
    DROP CHECK ck_sales_employee;

ALTER TABLE users
    ADD CONSTRAINT ck_staff_employee CHECK (role = 'OWNER' OR employee_id IS NOT NULL);

ALTER TABLE users
    MODIFY role ENUM('STAFF', 'MANAGER', 'OWNER') NOT NULL;

ALTER TABLE operation_logs
    MODIFY actor_role ENUM('STAFF', 'MANAGER', 'OWNER') NOT NULL;

-- 校验：应为 1 行 0 错
SELECT role, COUNT(*) AS accounts FROM users GROUP BY role;