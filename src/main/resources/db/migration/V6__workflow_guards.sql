-- 保留历史流程，同一单据至多有一个运行中的实例。旧实例沿用原模板。
ALTER TABLE wf_instance ADD COLUMN node_snapshot TEXT;
ALTER TABLE wf_instance ADD COLUMN initial_amount DECIMAL(18,2);
UPDATE wf_instance SET initial_amount = amount;
ALTER TABLE wf_instance ADD COLUMN running_biz_id BIGINT GENERATED ALWAYS AS (
    CASE WHEN status = 'RUNNING' THEN biz_id END
);
CREATE UNIQUE INDEX uk_wf_running_biz ON wf_instance (biz_type, running_biz_id);
CREATE INDEX idx_coord_instance ON wf_coordination (instance_id, status);
CREATE INDEX idx_cc_instance ON wf_cc (instance_id, receiver_role);
