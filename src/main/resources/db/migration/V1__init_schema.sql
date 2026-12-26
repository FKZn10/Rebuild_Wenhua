-- 金额单位为元，百分比 85.00 表示 85%。跨表关系由应用事务维护，阶段一通过集成测试核对。
-- 主键仅用于关联和稳定排序。业务编号另设唯一约束，逻辑删除后仍保留历史编号。
CREATE TABLE project_info (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '项目主键',
    project_code VARCHAR(32) NOT NULL COMMENT '项目编码',
    project_name VARCHAR(150) NOT NULL COMMENT '工程名称',
    budget_amount DECIMAL(18,2) NOT NULL COMMENT '项目总预算',
    contracted_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '非草稿合同的生效金额合计',
    paid_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '项目累计实付，不含冻结',
    manager_name VARCHAR(64) NOT NULL COMMENT '项目负责人',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '项目状态',
    version INT NOT NULL DEFAULT 0 COMMENT '项目汇总乐观锁版本，避免并发覆盖',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常，1 已删除',
    CONSTRAINT uk_project_code UNIQUE (project_code),
    CONSTRAINT ck_project_amounts CHECK (budget_amount >= 0 AND contracted_amount >= 0 AND paid_amount >= 0)
) COMMENT '工程项目与总预算';

CREATE TABLE counterparty (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '合作方主键',
    credit_code VARCHAR(18) NOT NULL COMMENT '统一社会信用代码',
    company_name VARCHAR(150) NOT NULL COMMENT '企业全称',
    party_type VARCHAR(20) NOT NULL COMMENT '合作方类别',
    bank_name VARCHAR(128) COMMENT '开户行',
    bank_account VARCHAR(64) COMMENT '银行账号，按文本保留前导零',
    contact_name VARCHAR(64) COMMENT '联系人',
    contact_phone VARCHAR(32) COMMENT '联系电话',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '合作方启用状态',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常，1 已删除',
    CONSTRAINT uk_counterparty_credit_code UNIQUE (credit_code)
) COMMENT '施工、供货、监理及设计合作方';

CREATE TABLE contract_info (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '合同主键',
    contract_no VARCHAR(32) NOT NULL COMMENT '合同编号',
    contract_name VARCHAR(150) NOT NULL COMMENT '合同名称',
    project_id BIGINT NOT NULL COMMENT '所属项目',
    counterparty_id BIGINT NOT NULL COMMENT '签约合作方',
    original_amount DECIMAL(18,2) NOT NULL COMMENT '合同原始金额，变更后仍保留',
    change_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '累计已通过的变更净额，核减为负',
    current_amount DECIMAL(18,2) NOT NULL COMMENT '原始金额加累计变更，草稿仅为拟签金额',
    frozen_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '已占用尚未实付的申请金额',
    paid_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '财务累计实付',
    max_pay_ratio DECIMAL(5,2) NOT NULL DEFAULT 100.00 COMMENT '最高支付百分比，独立于合同账面余额',
    sign_date DATE COMMENT '实际签约日，草稿可为空',
    start_date DATE COMMENT '履约开始日',
    end_date DATE COMMENT '履约结束日',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '合同状态',
    version INT NOT NULL DEFAULT 0 COMMENT '合同乐观锁版本，防止并发写入覆盖余额',
    created_by VARCHAR(64) NOT NULL COMMENT '合同登记人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，0 正常，1 已删除',
    CONSTRAINT uk_contract_no UNIQUE (contract_no),
    CONSTRAINT ck_contract_nonnegative CHECK (
        original_amount >= 0 AND current_amount >= 0 AND frozen_amount >= 0 AND paid_amount >= 0
    ),
    CONSTRAINT ck_contract_total CHECK (current_amount = original_amount + change_amount),
    CONSTRAINT ck_contract_balance CHECK (paid_amount + frozen_amount <= current_amount),
    CONSTRAINT ck_contract_ratio CHECK (max_pay_ratio > 0 AND max_pay_ratio <= 100)
) COMMENT '合同资金核心账本';

-- 台账既要按项目筛选，也要按合作方筛选，两个入口各自使用联合索引的首列。
CREATE INDEX idx_contract_project_status ON contract_info (project_id, status);
CREATE INDEX idx_contract_counterparty_status ON contract_info (counterparty_id, status);

CREATE TABLE contract_change (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '变更主键',
    change_no VARCHAR(32) NOT NULL COMMENT '变更单号',
    contract_id BIGINT NOT NULL COMMENT '所属合同',
    change_type VARCHAR(20) NOT NULL COMMENT '变更类别',
    change_amount DECIMAL(18,2) NOT NULL COMMENT '本次调整额，增补为正，核减为负',
    before_amount DECIMAL(18,2) NOT NULL COMMENT '变更前合同金额快照',
    after_amount DECIMAL(18,2) NOT NULL COMMENT '变更后合同金额快照',
    reason VARCHAR(500) NOT NULL COMMENT '变更依据',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '变更审批状态',
    applicant VARCHAR(64) NOT NULL COMMENT '申请人',
    approver VARCHAR(64) COMMENT '审批人',
    approved_at DATETIME COMMENT '作出审批决定的时间',
    version INT NOT NULL DEFAULT 0 COMMENT '变更单乐观锁版本，防止重复审批',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    CONSTRAINT uk_change_no UNIQUE (change_no),
    CONSTRAINT ck_change_snapshot CHECK (before_amount >= 0 AND after_amount >= 0
        AND after_amount = before_amount + change_amount)
) COMMENT '合同变更签证与金额快照';

-- 先定位合同和状态，再取时间范围内的变更记录。
CREATE INDEX idx_change_contract_status ON contract_change (contract_id, status, created_at);

CREATE TABLE payment_apply (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '付款申请主键',
    apply_no VARCHAR(32) NOT NULL COMMENT '付款申请单号',
    idempotency_key VARCHAR(64) NOT NULL COMMENT '同一次申请重试时复用的幂等键',
    contract_id BIGINT NOT NULL COMMENT '付款所属合同',
    project_id BIGINT NOT NULL COMMENT '申请所属项目，须与合同一致',
    counterparty_id BIGINT NOT NULL COMMENT '收款合作方，须与合同一致',
    pay_stage VARCHAR(20) NOT NULL COMMENT '付款阶段',
    apply_amount DECIMAL(18,2) NOT NULL COMMENT '本次申请金额，必须大于零',
    invoice_no VARCHAR(64) COMMENT '发票号码',
    remark VARCHAR(500) COMMENT '申请说明',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT '申请状态',
    applicant VARCHAR(64) NOT NULL COMMENT '申请人',
    approver VARCHAR(64) COMMENT '审批人',
    approve_remark VARCHAR(500) COMMENT '审批意见',
    approved_at DATETIME COMMENT '作出审批决定的时间',
    paid_at DATETIME COMMENT '财务实际付款时间',
    voucher_no VARCHAR(64) COMMENT '实付凭证号',
    version INT NOT NULL DEFAULT 0 COMMENT '付款单乐观锁版本，防止并发处理同一申请',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
    CONSTRAINT uk_payment_apply_no UNIQUE (apply_no),
    CONSTRAINT uk_payment_idem_key UNIQUE (idempotency_key),
    CONSTRAINT ck_payment_amount CHECK (apply_amount > 0)
) COMMENT '合同付款申请单';

-- 合同明细、项目待办和收款方查询各有不同的等值过滤条件。
CREATE INDEX idx_payment_contract_status ON payment_apply (contract_id, status);
CREATE INDEX idx_payment_project_status_time ON payment_apply (project_id, status, created_at);
CREATE INDEX idx_payment_counterparty_status ON payment_apply (counterparty_id, status);

-- 流水只追加。冻结、解冻、实付都要同时记录资金转出和转入后的余额。
CREATE TABLE fund_ledger (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '流水主键，同秒入账时按此排序',
    ledger_no VARCHAR(32) NOT NULL COMMENT '资金流水号',
    project_id BIGINT NOT NULL COMMENT '所属项目',
    contract_id BIGINT NOT NULL COMMENT '所属合同',
    biz_type VARCHAR(30) NOT NULL COMMENT '触发记账的业务动作',
    biz_no VARCHAR(32) NOT NULL COMMENT '合同、变更或付款单号',
    delta_amount DECIMAL(18,2) NOT NULL COMMENT '动作金额，变更带符号，审批通过不移款记零',
    before_frozen DECIMAL(18,2) NOT NULL COMMENT '记账前冻结额',
    after_frozen DECIMAL(18,2) NOT NULL COMMENT '记账后冻结额',
    before_paid DECIMAL(18,2) NOT NULL COMMENT '记账前累计实付',
    after_paid DECIMAL(18,2) NOT NULL COMMENT '记账后累计实付',
    before_available DECIMAL(18,2) NOT NULL COMMENT '记账前合同账面余额',
    after_available DECIMAL(18,2) NOT NULL COMMENT '记账后合同账面余额',
    operator VARCHAR(64) NOT NULL COMMENT '经办人',
    remark VARCHAR(500) COMMENT '入账说明',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入账时间',
    CONSTRAINT uk_ledger_no UNIQUE (ledger_no)
) COMMENT '合同资金流水，仅追加';

-- 合同维度回放余额，单据维度定位具体业务动作。
CREATE INDEX idx_ledger_contract_time ON fund_ledger (contract_id, created_at);
CREATE INDEX idx_ledger_biz ON fund_ledger (biz_type, biz_no);

CREATE TABLE approval_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '审批轨迹主键',
    biz_type VARCHAR(30) NOT NULL COMMENT '单据类型，CONTRACT_CHANGE 或 PAYMENT_APPLY',
    biz_id BIGINT NOT NULL COMMENT '单据主键，需结合类型定位',
    biz_no VARCHAR(32) NOT NULL COMMENT '业务单号',
    action VARCHAR(20) NOT NULL COMMENT '操作动作',
    from_status VARCHAR(20) NOT NULL COMMENT '动作前状态',
    to_status VARCHAR(20) NOT NULL COMMENT '动作后状态',
    operator VARCHAR(64) NOT NULL COMMENT '操作人',
    comment VARCHAR(500) COMMENT '操作说明',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间'
) COMMENT '变更与付款审批轨迹';

-- 不同单据表可能有相同主键，查询轨迹必须同时指定类型和主键。
CREATE INDEX idx_approval_biz ON approval_record (biz_type, biz_id, created_at);

CREATE TABLE outbox_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '发件箱主键',
    event_id VARCHAR(64) NOT NULL COMMENT '事件唯一标识，重投时保持不变',
    aggregate_type VARCHAR(40) NOT NULL COMMENT '事件所属业务对象类型',
    aggregate_id VARCHAR(64) NOT NULL COMMENT '业务对象标识',
    event_type VARCHAR(60) NOT NULL COMMENT '事件名称',
    payload TEXT NOT NULL COMMENT '事件内容，使用 JSON 文本便于跨库迁移',
    status VARCHAR(20) NOT NULL DEFAULT 'NEW' COMMENT '投递状态',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    next_retry_at DATETIME COMMENT '下次允许投递时间',
    last_error VARCHAR(500) COMMENT '最近一次失败摘要',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '事件创建时间',
    sent_at DATETIME COMMENT '投递成功时间',
    CONSTRAINT uk_outbox_event_id UNIQUE (event_id)
) COMMENT '本地事务发件箱，预留给异步投递';

-- 按投递状态等值过滤后，再按重试时间做范围扫描。
CREATE INDEX idx_outbox_status_retry ON outbox_event (status, next_retry_at);
