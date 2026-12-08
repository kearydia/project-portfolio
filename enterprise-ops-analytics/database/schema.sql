-- 仅在已完成认证、同名检查并新建的课程库中手动执行。
-- 文件不选择数据库、不创建账号、不改权限，也不覆盖已存在的表。
CREATE TABLE departments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(80) NOT NULL UNIQUE,
    enabled BOOLEAN NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE employees (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    employee_no VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL,
    department_id BIGINT NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE', 'LEFT') NOT NULL,
    CONSTRAINT fk_employee_department FOREIGN KEY (department_id) REFERENCES departments (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(80) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role ENUM('STAFF', 'MANAGER', 'OWNER') NOT NULL,
    enabled BOOLEAN NOT NULL,
    employee_id BIGINT UNIQUE,
    auth_version BIGINT NOT NULL DEFAULT 0,
    INDEX ix_users_enabled_role (role, enabled, id),
    CONSTRAINT ck_staff_employee CHECK (role = 'OWNER' OR employee_id IS NOT NULL),
    CONSTRAINT fk_user_employee FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE customers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    owner_id BIGINT NOT NULL,
    enabled BOOLEAN NOT NULL,
    INDEX ix_customer_owner_id (owner_id, id),
    CONSTRAINT fk_customer_owner FOREIGN KEY (owner_id) REFERENCES employees (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE products (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    sku VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL,
    enabled BOOLEAN NOT NULL,
    CONSTRAINT ck_product_price CHECK (unit_price >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 各大销售平台绑定。外部平台通过对接令牌写入订单。
CREATE TABLE sales_platforms (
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

-- 订单表：状态区分已完成/未完成/待返回/无效，只有已完成计入业绩。
CREATE TABLE sales_orders (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_no VARCHAR(40) NOT NULL UNIQUE,
    business_date DATE NOT NULL,
    customer_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL COMMENT '成交时部门快照 ID',
    platform_id BIGINT COMMENT '销售平台，空表示线下自营',
    external_no VARCHAR(80) COMMENT '平台侧订单号，用于对接幂等',
    status ENUM('COMPLETED', 'PENDING', 'RETURNING', 'VOID') NOT NULL DEFAULT 'COMPLETED',
    total_amount DECIMAL(18, 2) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    voided_by BIGINT,
    voided_at DATETIME(6),
    INDEX ix_order_date_id (business_date, id),
    INDEX ix_order_employee_date (employee_id, business_date, id),
    INDEX ix_order_department_date (department_id, business_date, id),
    UNIQUE KEY uk_order_platform_external (platform_id, external_no),
    CONSTRAINT ck_order_amount CHECK (total_amount >= 0),
    CONSTRAINT fk_order_customer FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_employee FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_department FOREIGN KEY (department_id) REFERENCES departments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_platform FOREIGN KEY (platform_id) REFERENCES sales_platforms (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_void_actor FOREIGN KEY (voided_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE sales_order_items (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    display_order INT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(12, 2) NOT NULL COMMENT '成交单价快照',
    line_amount DECIMAL(18, 2) NOT NULL,
    INDEX ix_item_order_line (order_id, display_order, id),
    CONSTRAINT ck_item_quantity CHECK (quantity > 0),
    CONSTRAINT ck_item_prices CHECK (unit_price >= 0 AND line_amount = quantity * unit_price),
    CONSTRAINT fk_item_order FOREIGN KEY (order_id) REFERENCES sales_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_item_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 业绩申诉：销售员对本人订单业绩提出质疑，负责人处理本部门，老板处理全部。
CREATE TABLE performance_appeals (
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

CREATE TABLE operation_logs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    occurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    actor_id BIGINT NOT NULL,
    actor_name VARCHAR(40) NOT NULL,
    actor_role ENUM('STAFF', 'MANAGER', 'OWNER') NOT NULL,
    action VARCHAR(32) NOT NULL,
    resource VARCHAR(32) NOT NULL,
    target_id BIGINT NOT NULL,
    before_json JSON,
    after_json JSON,
    INDEX ix_log_time (occurred_at, id),
    INDEX ix_log_actor_time (actor_id, occurred_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
