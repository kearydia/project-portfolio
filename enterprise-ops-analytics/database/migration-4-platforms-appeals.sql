-- 存量库升级：订单状态四态化、销售平台绑定、业绩申诉。
-- 只在已完成备份、确认没有其他客户端写入时执行一次。
-- 执行顺序：先建平台表 -> 扩容订单状态枚举 -> 改写存量值 -> 收紧枚举 -> 建申诉表。

CREATE TABLE IF NOT EXISTS sales_platforms (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE COMMENT '对接编码，导入与接口均按此识别',
    name VARCHAR(80) NOT NULL,
    kind ENUM('MALL', 'SHOP', 'SOCIAL', 'OTHER') NOT NULL,
    contact VARCHAR(120),
    token_hash CHAR(64) COMMENT '对接令牌的 SHA-256，不保存明文',
    token_hint VARCHAR(12),
    enabled BOOLEAN NOT NULL,
    token_issued_at DATETIME(6),
    last_sync_at DATETIME(6),
    INDEX ix_platform_enabled (enabled, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE sales_orders
    ADD COLUMN platform_id BIGINT NULL COMMENT '销售平台，空表示线下自营',
    ADD COLUMN external_no VARCHAR(80) NULL COMMENT '平台侧订单号，用于对接幂等';

ALTER TABLE sales_orders
    ADD CONSTRAINT fk_order_platform FOREIGN KEY (platform_id) REFERENCES sales_platforms (id) ON DELETE RESTRICT;

ALTER TABLE sales_orders
    ADD UNIQUE KEY uk_order_platform_external (platform_id, external_no);

ALTER TABLE sales_orders
    MODIFY status ENUM('ACTIVE', 'VOID', 'COMPLETED', 'PENDING', 'RETURNING') NOT NULL DEFAULT 'ACTIVE';

UPDATE sales_orders SET status = 'COMPLETED' WHERE status = 'ACTIVE';

ALTER TABLE sales_orders
    MODIFY status ENUM('COMPLETED', 'PENDING', 'RETURNING', 'VOID') NOT NULL DEFAULT 'COMPLETED';

CREATE TABLE IF NOT EXISTS performance_appeals (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL COMMENT '申诉人',
    department_id BIGINT NOT NULL COMMENT '申诉时部门快照',
    reason VARCHAR(500) NOT NULL,
    expected_amount DECIMAL(18, 2) COMMENT '申诉人主张的业绩金额，可空',
    status ENUM('OPEN', 'ACCEPTED', 'REJECTED', 'WITHDRAWN') NOT NULL DEFAULT 'OPEN',
    handler_id BIGINT,
    handle_note VARCHAR(500),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    handled_at DATETIME(6),
    version BIGINT NOT NULL DEFAULT 0,
    INDEX ix_appeal_status_time (status, created_at, id),
    INDEX ix_appeal_employee_time (employee_id, created_at, id),
    INDEX ix_appeal_department_time (department_id, created_at, id),
    CONSTRAINT ck_appeal_expected CHECK (expected_amount IS NULL OR expected_amount >= 0),
    CONSTRAINT fk_appeal_order FOREIGN KEY (order_id) REFERENCES sales_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeal_employee FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeal_department FOREIGN KEY (department_id) REFERENCES departments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_appeal_handler FOREIGN KEY (handler_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 校验：状态分布应只有四类，且没有 ACTIVE
SELECT status, COUNT(*) AS orders FROM sales_orders GROUP BY status;
SELECT COUNT(*) AS platforms FROM sales_platforms;