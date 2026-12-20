-- Sprint 2: inventory engine, purchasing, sales, transfers, returns and stocktakes.
-- Quantities are whole units (INT). Costs use DECIMAL(14,4), amounts DECIMAL(14,3).
-- Historical tables (movements, receipts, sales, invoices) are insert-only from the application.

CREATE TABLE IF NOT EXISTS customers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    email VARCHAR(254) NULL,
    phone VARCHAR(40) NULL,
    address TEXT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    KEY ix_customers_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stock_levels (
    product_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    quantity INT NOT NULL DEFAULT 0,
    minimum_quantity INT NOT NULL DEFAULT 0,
    average_cost DECIMAL(14, 4) NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (product_id, warehouse_id),
    KEY ix_stock_levels_warehouse (warehouse_id),
    CONSTRAINT chk_stock_levels_quantity CHECK (quantity >= 0),
    CONSTRAINT chk_stock_levels_minimum CHECK (minimum_quantity >= 0),
    CONSTRAINT chk_stock_levels_cost CHECK (average_cost >= 0),
    CONSTRAINT fk_stock_levels_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stock_levels_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stock_movements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movement_type VARCHAR(30) NOT NULL,
    product_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    quantity_change INT NOT NULL,
    quantity_after INT NOT NULL,
    unit_cost DECIMAL(14, 4) NULL,
    reference_type VARCHAR(30) NOT NULL,
    reference_id BIGINT NOT NULL,
    reference_code VARCHAR(40) NOT NULL,
    reason VARCHAR(255) NULL,
    user_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY ix_movements_created (created_at),
    KEY ix_movements_product (product_id, created_at),
    KEY ix_movements_warehouse (warehouse_id, created_at),
    KEY ix_movements_reference (reference_type, reference_id),
    CONSTRAINT chk_movements_change CHECK (quantity_change <> 0),
    CONSTRAINT chk_movements_type CHECK (movement_type IN ('PURCHASE_RECEIPT', 'SALE', 'TRANSFER_OUT', 'TRANSFER_IN',
        'CUSTOMER_RETURN', 'SUPPLIER_RETURN', 'ADJUSTMENT')),
    CONSTRAINT fk_movements_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT fk_movements_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_movements_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    notification_type VARCHAR(30) NOT NULL,
    title VARCHAR(150) NOT NULL,
    message VARCHAR(500) NOT NULL,
    required_permission VARCHAR(80) NOT NULL,
    product_id BIGINT NULL,
    warehouse_id BIGINT NULL,
    reference_code VARCHAR(40) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY ix_notifications_created (created_at),
    CONSTRAINT fk_notifications_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT,
    CONSTRAINT fk_notifications_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS notification_reads (
    notification_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (notification_id, user_id),
    CONSTRAINT fk_notification_reads_notification FOREIGN KEY (notification_id) REFERENCES notifications (id) ON DELETE CASCADE,
    CONSTRAINT fk_notification_reads_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS purchase_orders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_number VARCHAR(30) NULL,
    supplier_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    order_date DATE NOT NULL,
    expected_date DATE NULL,
    notes TEXT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    submitted_at DATETIME NULL,
    approved_by BIGINT NULL,
    approved_at DATETIME NULL,
    cancelled_by BIGINT NULL,
    cancelled_at DATETIME NULL,
    cancel_reason VARCHAR(255) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_purchase_orders_number (order_number),
    KEY ix_purchase_orders_status (status),
    KEY ix_purchase_orders_supplier (supplier_id),
    CONSTRAINT chk_purchase_orders_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'PARTIALLY_RECEIVED',
        'RECEIVED', 'CANCELLED')),
    CONSTRAINT fk_purchase_orders_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_orders_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_orders_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_orders_approved_by FOREIGN KEY (approved_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_purchase_orders_cancelled_by FOREIGN KEY (cancelled_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS purchase_order_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    purchase_order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    ordered_quantity INT NOT NULL,
    received_quantity INT NOT NULL DEFAULT 0,
    unit_cost DECIMAL(14, 4) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_purchase_order_lines_product (purchase_order_id, product_id),
    CONSTRAINT chk_po_lines_ordered CHECK (ordered_quantity > 0),
    CONSTRAINT chk_po_lines_received CHECK (received_quantity >= 0 AND received_quantity <= ordered_quantity),
    CONSTRAINT chk_po_lines_cost CHECK (unit_cost >= 0),
    CONSTRAINT fk_po_lines_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_po_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS goods_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    receipt_number VARCHAR(30) NULL,
    purchase_order_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    notes VARCHAR(255) NULL,
    received_by BIGINT NOT NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_goods_receipts_number (receipt_number),
    KEY ix_goods_receipts_order (purchase_order_id),
    CONSTRAINT fk_goods_receipts_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_goods_receipts_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_goods_receipts_user FOREIGN KEY (received_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS goods_receipt_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    goods_receipt_id BIGINT NOT NULL,
    purchase_order_line_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(14, 4) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_receipt_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_receipt_lines_receipt FOREIGN KEY (goods_receipt_id) REFERENCES goods_receipts (id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_lines_po_line FOREIGN KEY (purchase_order_line_id) REFERENCES purchase_order_lines (id) ON DELETE RESTRICT,
    CONSTRAINT fk_receipt_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS supplier_invoices (
    id BIGINT NOT NULL AUTO_INCREMENT,
    supplier_id BIGINT NOT NULL,
    purchase_order_id BIGINT NULL,
    invoice_reference VARCHAR(60) NOT NULL,
    invoice_date DATE NOT NULL,
    amount DECIMAL(14, 3) NOT NULL,
    recorded_by BIGINT NOT NULL,
    recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_supplier_invoices_reference (supplier_id, invoice_reference),
    KEY ix_supplier_invoices_order (purchase_order_id),
    CONSTRAINT chk_supplier_invoices_amount CHECK (amount >= 0),
    CONSTRAINT fk_supplier_invoices_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_invoices_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_invoices_user FOREIGN KEY (recorded_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS sales (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sale_number VARCHAR(30) NULL,
    warehouse_id BIGINT NOT NULL,
    customer_id BIGINT NULL,
    total_amount DECIMAL(14, 3) NOT NULL,
    sold_by BIGINT NOT NULL,
    sold_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_sales_number (sale_number),
    KEY ix_sales_sold_at (sold_at),
    CONSTRAINT chk_sales_total CHECK (total_amount >= 0),
    CONSTRAINT fk_sales_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sales_customer FOREIGN KEY (customer_id) REFERENCES customers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sales_user FOREIGN KEY (sold_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS sale_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sale_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(12, 3) NOT NULL,
    unit_cost DECIMAL(14, 4) NOT NULL,
    line_total DECIMAL(14, 3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_sale_lines_product (sale_id, product_id),
    CONSTRAINT chk_sale_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_sale_lines_sale FOREIGN KEY (sale_id) REFERENCES sales (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sale_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS sales_invoices (
    id BIGINT NOT NULL AUTO_INCREMENT,
    invoice_number VARCHAR(30) NULL,
    sale_id BIGINT NOT NULL,
    total_amount DECIMAL(14, 3) NOT NULL,
    issued_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_sales_invoices_number (invoice_number),
    UNIQUE KEY uq_sales_invoices_sale (sale_id),
    CONSTRAINT fk_sales_invoices_sale FOREIGN KEY (sale_id) REFERENCES sales (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stock_transfers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transfer_number VARCHAR(30) NULL,
    source_warehouse_id BIGINT NOT NULL,
    destination_warehouse_id BIGINT NOT NULL,
    notes VARCHAR(255) NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stock_transfers_number (transfer_number),
    CONSTRAINT chk_stock_transfers_distinct CHECK (source_warehouse_id <> destination_warehouse_id),
    CONSTRAINT fk_transfers_source FOREIGN KEY (source_warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfers_destination FOREIGN KEY (destination_warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfers_user FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stock_transfer_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transfer_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(14, 4) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_transfer_lines_product (transfer_id, product_id),
    CONSTRAINT chk_transfer_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_transfer_lines_transfer FOREIGN KEY (transfer_id) REFERENCES stock_transfers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS customer_returns (
    id BIGINT NOT NULL AUTO_INCREMENT,
    return_number VARCHAR(30) NULL,
    sale_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    reason VARCHAR(255) NOT NULL,
    refund_amount DECIMAL(14, 3) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_customer_returns_number (return_number),
    KEY ix_customer_returns_sale (sale_id),
    CONSTRAINT fk_customer_returns_sale FOREIGN KEY (sale_id) REFERENCES sales (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_returns_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_returns_user FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS customer_return_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_return_id BIGINT NOT NULL,
    sale_line_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    restock BOOLEAN NOT NULL,
    refund_amount DECIMAL(14, 3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_customer_return_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_customer_return_lines_return FOREIGN KEY (customer_return_id) REFERENCES customer_returns (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_return_lines_sale_line FOREIGN KEY (sale_line_id) REFERENCES sale_lines (id) ON DELETE RESTRICT,
    CONSTRAINT fk_customer_return_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS supplier_returns (
    id BIGINT NOT NULL AUTO_INCREMENT,
    return_number VARCHAR(30) NULL,
    purchase_order_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    dispatched_by BIGINT NULL,
    dispatched_at DATETIME NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_supplier_returns_number (return_number),
    KEY ix_supplier_returns_order (purchase_order_id),
    CONSTRAINT chk_supplier_returns_status CHECK (status IN ('PENDING', 'DISPATCHED', 'CANCELLED')),
    CONSTRAINT fk_supplier_returns_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_returns_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_returns_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_returns_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_returns_dispatched_by FOREIGN KEY (dispatched_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS supplier_return_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    supplier_return_id BIGINT NOT NULL,
    purchase_order_line_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_cost DECIMAL(14, 4) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_supplier_return_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_supplier_return_lines_return FOREIGN KEY (supplier_return_id) REFERENCES supplier_returns (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_return_lines_po_line FOREIGN KEY (purchase_order_line_id) REFERENCES purchase_order_lines (id) ON DELETE RESTRICT,
    CONSTRAINT fk_supplier_return_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stocktakes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    stocktake_number VARCHAR(30) NULL,
    warehouse_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    notes VARCHAR(255) NULL,
    started_by BIGINT NOT NULL,
    started_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finalized_by BIGINT NULL,
    finalized_at DATETIME NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stocktakes_number (stocktake_number),
    KEY ix_stocktakes_warehouse_status (warehouse_id, status),
    CONSTRAINT chk_stocktakes_status CHECK (status IN ('IN_PROGRESS', 'FINALIZED', 'CANCELLED')),
    CONSTRAINT fk_stocktakes_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stocktakes_started_by FOREIGN KEY (started_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stocktakes_finalized_by FOREIGN KEY (finalized_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS stocktake_lines (
    id BIGINT NOT NULL AUTO_INCREMENT,
    stocktake_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    expected_quantity INT NOT NULL,
    counted_quantity INT NULL,
    final_system_quantity INT NULL,
    adjustment_quantity INT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_stocktake_lines_product (stocktake_id, product_id),
    CONSTRAINT chk_stocktake_lines_counted CHECK (counted_quantity IS NULL OR counted_quantity >= 0),
    CONSTRAINT fk_stocktake_lines_stocktake FOREIGN KEY (stocktake_id) REFERENCES stocktakes (id) ON DELETE RESTRICT,
    CONSTRAINT fk_stocktake_lines_product FOREIGN KEY (product_id) REFERENCES products (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO permissions (code, description) VALUES
    ('CUSTOMER_CREATE', 'Create customers'),
    ('CUSTOMER_EDIT', 'Edit and deactivate customers'),
    ('STOCK_THRESHOLD_EDIT', 'Edit minimum stock thresholds'),
    ('PURCHASE_ORDER_CREATE', 'Create, edit and submit draft purchase orders'),
    ('PURCHASE_ORDER_APPROVE', 'Approve submitted purchase orders'),
    ('PURCHASE_ORDER_CANCEL', 'Cancel purchase orders'),
    ('GOODS_RECEIPT_CREATE', 'Record goods receipts'),
    ('SUPPLIER_INVOICE_CREATE', 'Record supplier invoices'),
    ('TRANSFER_CREATE', 'Transfer stock between warehouses'),
    ('CUSTOMER_RETURN_CREATE', 'Record customer returns'),
    ('SUPPLIER_RETURN_MANAGE', 'Create and dispatch supplier returns'),
    ('STOCKTAKE_CREATE', 'Start stocktakes and enter counted quantities'),
    ('STOCK_ADJUST', 'Finalize stocktakes and adjust stock');

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role_row.id, permission_row.id
FROM roles role_row
CROSS JOIN permissions permission_row
WHERE role_row.name = 'ADMIN';

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role_row.id, permission_row.id
FROM roles role_row
JOIN permissions permission_row
  ON permission_row.code IN (
      'CUSTOMER_CREATE', 'CUSTOMER_EDIT', 'STOCK_THRESHOLD_EDIT', 'PURCHASE_ORDER_CREATE',
      'PURCHASE_ORDER_APPROVE', 'PURCHASE_ORDER_CANCEL', 'GOODS_RECEIPT_CREATE', 'SUPPLIER_INVOICE_CREATE',
      'TRANSFER_CREATE', 'CUSTOMER_RETURN_CREATE', 'SUPPLIER_RETURN_MANAGE', 'STOCKTAKE_CREATE', 'STOCK_ADJUST',
      'SALE_CREATE', 'SALE_COMPLETE'
  )
WHERE role_row.name = 'MANAGER';

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role_row.id, permission_row.id
FROM roles role_row
JOIN permissions permission_row
  ON permission_row.code IN (
      'PURCHASE_ORDER_VIEW', 'GOODS_RECEIPT_CREATE', 'TRANSFER_CREATE', 'STOCKTAKE_CREATE',
      'RETURN_VIEW', 'SUPPLIER_RETURN_MANAGE'
  )
WHERE role_row.name = 'STOCK_EMPLOYEE';

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT role_row.id, permission_row.id
FROM roles role_row
JOIN permissions permission_row
  ON permission_row.code IN ('CUSTOMER_CREATE', 'CUSTOMER_EDIT', 'CUSTOMER_RETURN_CREATE')
WHERE role_row.name = 'SALES_EMPLOYEE';

INSERT IGNORE INTO customers (id, name, active) VALUES (1, 'Walk-in customer', TRUE)
