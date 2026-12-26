-- 仅做发号协调，和业务写入一起提交或回滚。不同单据类型分别加锁。
CREATE TABLE business_sequence (
    kind VARCHAR(8) PRIMARY KEY,
    last_no VARCHAR(32)
);
INSERT INTO business_sequence (kind) VALUES ('FK'), ('LS'), ('PZ');

-- 普通查询无法排除两份合同同时使用同一发票。历史驳回、撤回和空发票均映射为 NULL。
ALTER TABLE payment_apply ADD COLUMN active_invoice_no VARCHAR(64) GENERATED ALWAYS AS (
    CASE WHEN status NOT IN ('REJECTED', 'WITHDRAWN') THEN NULLIF(TRIM(invoice_no), '') END
);
CREATE UNIQUE INDEX uk_payment_active_invoice ON payment_apply (active_invoice_no);
