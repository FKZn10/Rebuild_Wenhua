-- V5: 文华学院高校设施升级与修缮全闭环（会签引擎 + 修缮立项 + 采购登记 + 施工过程 + 工程结算）
-- 同时保持对既有 8 张表和全部既有账本流水 0 误差的完整兼容（H2 MySQL 模式 & MySQL 8.4 双兼容）。

-- ==================== 1. 扩展既有核心表字段 ====================
ALTER TABLE project_info ADD COLUMN fund_code VARCHAR(32) COMMENT '经费编号';
ALTER TABLE project_info ADD COLUMN fund_name VARCHAR(120) COMMENT '经费名称';
ALTER TABLE project_info ADD COLUMN fund_year INT NOT NULL DEFAULT 2026 COMMENT '预算年度';
ALTER TABLE project_info ADD COLUMN fund_source VARCHAR(32) NOT NULL DEFAULT 'FISCAL' COMMENT '资金来源：FISCAL 财政拨款 / SELF_FUNDED 学校自筹';
ALTER TABLE project_info ADD COLUMN building_name VARCHAR(64) COMMENT '所属校园楼栋';
ALTER TABLE project_info ADD COLUMN repair_id BIGINT COMMENT '来源修缮申报单ID';

ALTER TABLE contract_info ADD COLUMN parent_contract_id BIGINT COMMENT '主合同ID（补充协议时填写）';
ALTER TABLE contract_info ADD COLUMN procurement_id BIGINT COMMENT '关联采购结果ID';
ALTER TABLE contract_info ADD COLUMN need_audit_push TINYINT NOT NULL DEFAULT 0 COMMENT '是否推送审计：0否 1是';
ALTER TABLE contract_info ADD COLUMN audit_push_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT '审计推送状态：NONE/PENDING/SENT/FAILED';
ALTER TABLE contract_info ADD COLUMN wf_instance_id BIGINT COMMENT '关联合同会签流程实例ID';
ALTER TABLE contract_info ADD COLUMN settled_amount DECIMAL(18,2) COMMENT '工程结算审定金额';
ALTER TABLE contract_info ADD COLUMN retention_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '质保金留存金额';
ALTER TABLE contract_info ADD COLUMN retention_due_date DATE COMMENT '质保金到期日期';

ALTER TABLE contract_change ADD COLUMN is_price_visa TINYINT NOT NULL DEFAULT 1 COMMENT '是否价格签证：0否 1是';
ALTER TABLE contract_change ADD COLUMN assessed_amount DECIMAL(18,2) COMMENT '投控核定测算金额';
ALTER TABLE contract_change ADD COLUMN need_audit_confirm TINYINT NOT NULL DEFAULT 0 COMMENT '是否需审计审定：0否 1是';
ALTER TABLE contract_change ADD COLUMN wf_instance_id BIGINT COMMENT '关联变更会签流程实例ID';

ALTER TABLE payment_apply ADD COLUMN approved_amount DECIMAL(18,2) COMMENT '投控核定金额（默认等于申请金额）';
ALTER TABLE payment_apply ADD COLUMN deduct_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '本次核减金额';
ALTER TABLE payment_apply ADD COLUMN deduct_reason VARCHAR(500) COMMENT '核减理由';
ALTER TABLE payment_apply ADD COLUMN fund_source VARCHAR(32) NOT NULL DEFAULT 'FISCAL' COMMENT '资金来源：FISCAL 财政拨款 / SELF_FUNDED 学校自筹';
ALTER TABLE payment_apply ADD COLUMN is_settlement TINYINT NOT NULL DEFAULT 0 COMMENT '是否为结算款：0否 1是';
ALTER TABLE payment_apply ADD COLUMN need_audit_push TINYINT NOT NULL DEFAULT 0 COMMENT '是否推送审计：0否 1是';
ALTER TABLE payment_apply ADD COLUMN audit_push_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT '审计推送状态：NONE/PENDING/SENT/FAILED';
ALTER TABLE payment_apply ADD COLUMN wf_instance_id BIGINT COMMENT '关联付款会签流程实例ID';

INSERT INTO business_sequence (kind) VALUES ('BX'), ('CG'), ('RX'), ('XK'), ('YS'), ('JS'), ('LC');

-- ==================== 2. 通用会签与流程引擎（6 张表） ====================
CREATE TABLE wf_definition (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '流程模板主键',
    code VARCHAR(40) NOT NULL COMMENT '模板编码',
    name VARCHAR(120) NOT NULL COMMENT '模板名称',
    biz_type VARCHAR(40) NOT NULL COMMENT '适用单据类型',
    version INT NOT NULL DEFAULT 1 COMMENT '模板版本',
    active TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用',
    description VARCHAR(500) COMMENT '模板说明',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_wf_def_code UNIQUE (code)
) COMMENT '审批与会签流程模板';

CREATE TABLE wf_node (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '节点主键',
    definition_id BIGINT NOT NULL COMMENT '所属流程模板ID',
    step_order INT NOT NULL COMMENT '步骤序号（升序执行）',
    node_code VARCHAR(40) NOT NULL COMMENT '节点编码',
    node_name VARCHAR(80) NOT NULL COMMENT '节点名称',
    approval_mode VARCHAR(20) NOT NULL DEFAULT 'SERIAL' COMMENT '审批方式：SERIAL 串行 / PARALLEL_ALL 并行全签 / OR_ANY 或签',
    assignee_roles VARCHAR(200) NOT NULL COMMENT '办理角色列表，逗号分隔，如 ADMIN,AUDIT,FINANCE',
    min_amount DECIMAL(18,2) COMMENT '生效金额下限（含），为空表示不限',
    max_amount DECIMAL(18,2) COMMENT '生效金额上限（不含），为空表示不限',
    editable_fields VARCHAR(255) COMMENT '该节点允许填写的业务字段，逗号分隔',
    allow_coordination TINYINT NOT NULL DEFAULT 1 COMMENT '是否允许发起沟通协办',
    allow_return TINYINT NOT NULL DEFAULT 1 COMMENT '是否允许退回',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) COMMENT '流程节点与权限配置';

CREATE INDEX idx_wf_node_def ON wf_node (definition_id, step_order);

CREATE TABLE wf_instance (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '流程实例主键',
    instance_no VARCHAR(32) NOT NULL COMMENT '流程单号',
    definition_id BIGINT NOT NULL COMMENT '模板ID',
    definition_code VARCHAR(40) NOT NULL COMMENT '模板编码',
    biz_type VARCHAR(40) NOT NULL COMMENT '业务类型',
    biz_id BIGINT NOT NULL COMMENT '业务单据ID',
    biz_no VARCHAR(32) NOT NULL COMMENT '业务单号',
    title VARCHAR(200) NOT NULL COMMENT '流程标题',
    project_id BIGINT COMMENT '所属项目ID',
    amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '关联金额（用于金额分流）',
    status VARCHAR(20) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/APPROVED/REJECTED/RETURNED/WITHDRAWN/VOIDED',
    current_step INT NOT NULL DEFAULT 1 COMMENT '当前步骤序号',
    current_node_name VARCHAR(80) COMMENT '当前节点名称',
    initiator_id VARCHAR(32) NOT NULL COMMENT '发起人ID',
    initiator_name VARCHAR(64) NOT NULL COMMENT '发起人姓名',
    need_audit_push TINYINT NOT NULL DEFAULT 0 COMMENT '是否需要推送审计',
    audit_push_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/PENDING/SENT/FAILED',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at DATETIME COMMENT '流程完结时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_wf_instance_no UNIQUE (instance_no)
) COMMENT '流程运行实例';

CREATE INDEX idx_wf_inst_biz ON wf_instance (biz_type, biz_id);
CREATE INDEX idx_wf_inst_status ON wf_instance (status, created_at);

CREATE TABLE wf_task (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '待办任务主键',
    instance_id BIGINT NOT NULL COMMENT '所属流程实例ID',
    node_id BIGINT NOT NULL COMMENT '节点配置ID',
    step_order INT NOT NULL COMMENT '步骤序号',
    node_code VARCHAR(40) NOT NULL COMMENT '节点编码',
    node_name VARCHAR(80) NOT NULL COMMENT '节点名称',
    approval_mode VARCHAR(20) NOT NULL DEFAULT 'SERIAL' COMMENT '审批方式',
    assignee_role VARCHAR(32) NOT NULL COMMENT '目标办理角色',
    assignee_user_id VARCHAR(32) COMMENT '指定办理人ID',
    assignee_name VARCHAR(64) COMMENT '实际办理人姓名',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/COMMUNICATING/APPROVED/REJECTED/RETURNED/CANCELED',
    action_comment VARCHAR(500) COMMENT '审批意见',
    editable_fields VARCHAR(255) COMMENT '当前节点可填字段',
    field_payload TEXT COMMENT '本节点提交的业务字段JSON',
    read_flag TINYINT NOT NULL DEFAULT 0 COMMENT '已读标记',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME COMMENT '办理时间'
) COMMENT '待办与会签任务表';

CREATE INDEX idx_wf_task_inst ON wf_task (instance_id, step_order, status);
CREATE INDEX idx_wf_task_role ON wf_task (assignee_role, status, created_at);

CREATE TABLE wf_coordination (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '沟通协办主键',
    instance_id BIGINT NOT NULL COMMENT '所属流程实例ID',
    parent_task_id BIGINT NOT NULL COMMENT '发起沟通的主待办任务ID',
    biz_no VARCHAR(32) NOT NULL COMMENT '业务单号',
    title VARCHAR(200) NOT NULL COMMENT '沟通主题',
    requester_user_id VARCHAR(32) NOT NULL COMMENT '发起人ID',
    requester_name VARCHAR(64) NOT NULL COMMENT '发起人姓名',
    target_role VARCHAR(32) NOT NULL COMMENT '被征询角色',
    target_user_id VARCHAR(32) COMMENT '被征询人ID',
    target_name VARCHAR(64) COMMENT '被征询人姓名',
    request_comment VARCHAR(500) NOT NULL COMMENT '征询说明',
    feedback_comment VARCHAR(500) COMMENT '反馈意见',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/REPLIED/CANCELED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    replied_at DATETIME COMMENT '反馈时间'
) COMMENT '临时沟通会签（待反馈/已反馈）';

CREATE INDEX idx_wf_coord_task ON wf_coordination (parent_task_id, status);
CREATE INDEX idx_wf_coord_target ON wf_coordination (target_role, status, created_at);

CREATE TABLE wf_cc (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '抄送主键',
    instance_id BIGINT NOT NULL COMMENT '流程实例ID',
    biz_type VARCHAR(40) NOT NULL COMMENT '业务类型',
    biz_no VARCHAR(32) NOT NULL COMMENT '业务单号',
    title VARCHAR(200) NOT NULL COMMENT '抄送标题',
    sender_name VARCHAR(64) NOT NULL COMMENT '抄送发起人',
    receiver_role VARCHAR(32) NOT NULL COMMENT '接收角色',
    receiver_user_id VARCHAR(32) COMMENT '接收人ID',
    receiver_name VARCHAR(64) COMMENT '接收人姓名',
    read_flag TINYINT NOT NULL DEFAULT 0 COMMENT '是否已阅',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at DATETIME COMMENT '阅读时间'
) COMMENT '流程抄送记录';

CREATE INDEX idx_wf_cc_recv ON wf_cc (receiver_role, read_flag, created_at);

-- ==================== 3. 高校修缮立项、采购与结算（3 张表） ====================
CREATE TABLE repair_report (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '修缮申报主键',
    report_no VARCHAR(32) NOT NULL COMMENT '报修单号',
    title VARCHAR(150) NOT NULL COMMENT '修缮/设施升级事项名称',
    building_name VARCHAR(64) NOT NULL COMMENT '所属楼栋（如博学楼、图书馆、学生公寓）',
    location_detail VARCHAR(150) COMMENT '具体部位',
    reporter_dept VARCHAR(64) NOT NULL COMMENT '报修/申报院系或部门',
    reporter_name VARCHAR(64) NOT NULL COMMENT '报修联系人',
    reporter_phone VARCHAR(32) COMMENT '联系电话',
    estimated_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '估算金额(元)',
    description VARCHAR(500) NOT NULL COMMENT '隐患或升级需求描述',
    route_type VARCHAR(24) NOT NULL DEFAULT 'PENDING_TRIAGE' COMMENT 'PENDING_TRIAGE待分流/WARRANTY保修返修/MINOR_REPAIR零星维修/FORMAL_PROJECT正式立项',
    triage_remark VARCHAR(500) COMMENT '分流核实说明',
    linked_contract_id BIGINT COMMENT '关联原保修合同或零星框架合同ID',
    linked_project_id BIGINT COMMENT '转正式立项后关联项目ID',
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN待处理/IN_PROGRESS实施中/CLOSED已销项',
    closed_at DATETIME COMMENT '销项时间',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_repair_report_no UNIQUE (report_no)
) COMMENT '校园修缮与设施升级申报台账';

CREATE TABLE procurement_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '采购结果主键',
    proc_no VARCHAR(32) NOT NULL COMMENT '采购编号',
    project_id BIGINT NOT NULL COMMENT '关联项目ID',
    title VARCHAR(150) NOT NULL COMMENT '采购事项名称',
    proc_method VARCHAR(32) NOT NULL COMMENT 'OPEN_TENDER公开招标/COMPETITIVE_NEGOTIATION竞争性磋商/FRAMEWORK框架协议/DIRECT直接采购',
    winner_counterparty_id BIGINT NOT NULL COMMENT '中标/成交单位ID',
    deal_amount DECIMAL(18,2) NOT NULL COMMENT '成交金额(元)',
    deal_date DATE NOT NULL COMMENT '中标/成交日期',
    doc_ref VARCHAR(120) COMMENT '中标通知书或采购依据编号',
    remark VARCHAR(500) COMMENT '采购说明',
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED' COMMENT 'COMPLETED已成交/CONTRACTED已签合同',
    created_by VARCHAR(64) NOT NULL COMMENT '经办人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_proc_no UNIQUE (proc_no),
    CONSTRAINT ck_proc_amount CHECK (deal_amount > 0)
) COMMENT '校内采购结果登记';

CREATE INDEX idx_proc_project ON procurement_record (project_id, status);

CREATE TABLE project_settlement (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '工程结算主键',
    settlement_no VARCHAR(32) NOT NULL COMMENT '结算单号',
    project_id BIGINT NOT NULL COMMENT '所属项目ID',
    contract_id BIGINT NOT NULL COMMENT '所属合同ID',
    acceptance_id BIGINT COMMENT '关联竣工验收单ID',
    submitted_amount DECIMAL(18,2) NOT NULL COMMENT '送审造价(元)',
    prelim_amount DECIMAL(18,2) COMMENT '初步审核造价(元)',
    approved_amount DECIMAL(18,2) COMMENT '审定造价(元)',
    retention_rate DECIMAL(5,2) NOT NULL DEFAULT 3.00 COMMENT '质保金预留比例(%)',
    retention_amount DECIMAL(18,2) NOT NULL DEFAULT 0.00 COMMENT '预留质保金金额(元)',
    retention_due_date DATE COMMENT '质保金到期日期',
    audit_feedback VARCHAR(500) COMMENT '审计反馈意见',
    need_audit_push TINYINT NOT NULL DEFAULT 1 COMMENT '是否推送审计',
    audit_push_status VARCHAR(20) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/PENDING/SENT/FAILED',
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED' COMMENT 'SUBMITTED已送审/PRELIM_DONE已初审/AUDIT_SENT已推审计/APPROVED已审定/REJECTED已驳回',
    wf_instance_id BIGINT COMMENT '关联结算审批流程ID',
    applicant VARCHAR(64) NOT NULL COMMENT '经办人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    approved_at DATETIME COMMENT '审定完成时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_settlement_no UNIQUE (settlement_no),
    CONSTRAINT ck_settlement_sub CHECK (submitted_amount > 0)
) COMMENT '工程结算送审、初审与审定台账';

CREATE INDEX idx_settlement_contract ON project_settlement (contract_id, status);

-- ==================== 4. 施工过程管理（3 张表） ====================
CREATE TABLE site_entry_apply (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '入校审批主键',
    apply_no VARCHAR(32) NOT NULL COMMENT '入校申请单号',
    project_id BIGINT NOT NULL COMMENT '所属项目ID',
    contract_id BIGINT NOT NULL COMMENT '关联合同ID',
    contractor_name VARCHAR(150) NOT NULL COMMENT '施工单位名称',
    site_leader VARCHAR(64) NOT NULL COMMENT '现场负责人',
    leader_phone VARCHAR(32) NOT NULL COMMENT '联系电话',
    work_location VARCHAR(120) NOT NULL COMMENT '校内施工地点',
    plan_period VARCHAR(80) NOT NULL COMMENT '计划施工周期',
    work_summary VARCHAR(500) NOT NULL COMMENT '施工内容概述',
    workers_json TEXT NOT NULL COMMENT '入校人员及车辆报备JSON（展示按权限脱敏身份证）',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING审批中/APPROVED已核准/REJECTED已驳回',
    wf_instance_id BIGINT COMMENT '关联入校审批流程ID',
    applicant VARCHAR(64) NOT NULL COMMENT '申报人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_site_entry_no UNIQUE (apply_no)
) COMMENT '校内施工入校审批与人员车辆报备';

CREATE TABLE site_permit_apply (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '施工许可主键',
    permit_no VARCHAR(32) NOT NULL COMMENT '许可单号',
    project_id BIGINT NOT NULL COMMENT '所属项目ID',
    contract_id BIGINT NOT NULL COMMENT '关联合同ID',
    permit_type VARCHAR(24) NOT NULL COMMENT 'START_WORK开工报审/HOT_WORK动火作业/TEMP_POWER_WATER临水临电',
    apply_unit VARCHAR(150) NOT NULL COMMENT '申请单位',
    location VARCHAR(120) NOT NULL COMMENT '作业/施工地点',
    hazard_level VARCHAR(32) COMMENT '动火级别或负荷说明',
    plan_start DATE NOT NULL COMMENT '计划开始日期',
    plan_end DATE COMMENT '计划结束日期',
    leader_name VARCHAR(64) NOT NULL COMMENT '作业负责人',
    leader_phone VARCHAR(32) NOT NULL COMMENT '联系方式',
    content VARCHAR(500) NOT NULL COMMENT '作业内容与安全措施',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING审批中/APPROVED已核准/REJECTED已驳回',
    wf_instance_id BIGINT COMMENT '关联流程ID',
    applicant VARCHAR(64) NOT NULL COMMENT '申请人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_site_permit_no UNIQUE (permit_no)
) COMMENT '开工报审、动火及临水临电作业许可';

CREATE TABLE completion_acceptance (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '竣工验收主键',
    acceptance_no VARCHAR(32) NOT NULL COMMENT '验收单号',
    project_id BIGINT NOT NULL COMMENT '所属项目ID',
    contract_id BIGINT NOT NULL COMMENT '所属合同ID',
    repair_id BIGINT COMMENT '关联修缮单ID（验收通过可销项）',
    acceptance_date DATE NOT NULL COMMENT '验收日期',
    scope_summary VARCHAR(500) NOT NULL COMMENT '验收部位及内容',
    rectifications VARCHAR(500) COMMENT '整改项与复验记录',
    conclusion VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待验/PASS合格/RECTIFY需整改',
    hazard_closed TINYINT NOT NULL DEFAULT 0 COMMENT '原修缮隐患是否已销项',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING审批中/APPROVED验收通过/REJECTED需整改退回',
    wf_instance_id BIGINT COMMENT '关联联合验收会签流程ID',
    applicant VARCHAR(64) NOT NULL COMMENT '经办人',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_acceptance_no UNIQUE (acceptance_no)
) COMMENT '工程竣工联合验收与整改销项';

-- ==================== 5. 校准为文华学院高校设施升级演示数据 ====================
-- 保持既有主键、金额与 12 笔流水 100% 余额一致，仅替换名称与补齐高校经费/楼栋信息。
UPDATE project_info
SET project_name = '博学楼智慧教室与管网设施升级工程',
    fund_code = 'WH-JF-2026-01',
    fund_name = '教学设施改善专项经费',
    fund_year = 2026,
    fund_source = 'FISCAL',
    building_name = '博学楼'
WHERE id = 1;

UPDATE project_info
SET project_name = '学生公寓配电及空调增容改造工程',
    fund_code = 'WH-JF-2026-02',
    fund_name = '校园后勤保障自筹专项',
    fund_year = 2026,
    fund_source = 'SELF_FUNDED',
    building_name = '红枫学生公寓1-4栋'
WHERE id = 2;

INSERT INTO project_info
    (id, project_code, project_name, budget_amount, contracted_amount, paid_amount,
     manager_name, status, fund_code, fund_name, fund_year, fund_source, building_name, created_at, updated_at)
VALUES
    (3, 'XM-2026-003', '图书馆消防与暖通空调系统改造工程', 8000000.00, 0.00, 0.00,
     '周明', 'ACTIVE', 'WH-JF-2026-03', '校园消防安全专项经费', 2026, 'FISCAL', '图书馆',
     '2026-04-02 09:00:00', '2026-04-02 09:00:00');

UPDATE counterparty SET company_name = '武汉光谷建工集团有限公司', bank_name = '中国建设银行武汉光谷支行', contact_phone = '027-87590001' WHERE id = 1;
UPDATE counterparty SET company_name = '湖北华电智慧电气有限公司', bank_name = '中国工商银行武汉关山支行', contact_phone = '027-87590002' WHERE id = 2;
UPDATE counterparty SET company_name = '湖北楚天工程监理有限公司', bank_name = '招商银行武汉东湖支行', contact_phone = '027-87590003' WHERE id = 3;

INSERT INTO counterparty
    (id, credit_code, company_name, party_type, bank_name, bank_account, contact_name, contact_phone, created_at, updated_at)
VALUES
    (4, '91420100MA00000004', '武汉中南建筑设计院有限公司', 'DESIGN', '中国银行武汉鲁巷支行', '000000000000000004',
     '赵工', '027-87590004', '2026-02-05 09:00:00', '2026-02-05 09:00:00');

UPDATE contract_info
SET contract_name = '博学楼智慧教室及管网改造施工合同',
    need_audit_push = 1,
    audit_push_status = 'SENT'
WHERE id = 1;

UPDATE contract_info
SET contract_name = '博学楼多媒体与配电设备采购合同',
    need_audit_push = 0,
    audit_push_status = 'NONE'
WHERE id = 2;

UPDATE contract_info
SET contract_name = '学生公寓配电增容工程监理合同',
    need_audit_push = 1,
    audit_push_status = 'NONE'
WHERE id = 3;

UPDATE contract_change
SET reason = '博学楼北侧地下给排水管网老化，现场复测增设管廊与检查井',
    assessed_amount = 1500000.00,
    need_audit_confirm = 1
WHERE id = 1;

UPDATE payment_apply SET remark = '博学楼智慧教室首期施工进度款', approved_amount = apply_amount, fund_source = 'FISCAL', need_audit_push = 1, audit_push_status = 'SENT' WHERE id = 1;
UPDATE payment_apply SET remark = '管廊分项计量款（缺少监理签章退回）', approved_amount = apply_amount, fund_source = 'FISCAL' WHERE id = 2;
UPDATE payment_apply SET remark = '首批多媒体及配电柜到货验收款', approved_amount = apply_amount, fund_source = 'FISCAL' WHERE id = 3;
UPDATE payment_apply SET remark = '博学楼二期进度款，含已补齐签章的管廊改造', approved_amount = apply_amount, fund_source = 'FISCAL', need_audit_push = 1, audit_push_status = 'PENDING' WHERE id = 4;

-- ==================== 6. 预置 6 套高校标准审批与会签流程模板 ====================
INSERT INTO wf_definition (id, code, name, biz_type, version, active, description) VALUES
    (1, 'WF_CONTRACT_SIGN', '合同多部门并行会签流程', 'CONTRACT_SIGN', 1, 1, '基建后勤、审计法务、计划财务并行全签，≥50万加走分管校领导终审'),
    (2, 'WF_CONTRACT_CHANGE', '变更签证金额分级会签流程', 'CONTRACT_CHANGE', 1, 1, '投控/审计核定测算金额；<10万基建科/处长，≥10万基建+审计会签，≥50万加走校领导'),
    (3, 'WF_PAYMENT_APPLY', '工程资金支付会签流程', 'PAYMENT_APPLY', 1, 1, '投控核定金额(支持部分核减释放差额) → 基建与财务复核并行会签 → ≥50万校领导终审'),
    (4, 'WF_SITE_ENTRY', '施工人员入校审批流程', 'SITE_ENTRY', 1, 1, '基建与后勤处核验入校人员车辆及安全承诺'),
    (5, 'WF_SITE_PERMIT', '开工及动火临水临电许可流程', 'SITE_PERMIT', 1, 1, '基建与后勤处核查作业安全措施并签发许可'),
    (6, 'WF_COMPLETION_ACCEPTANCE', '工程竣工联合验收会签流程', 'COMPLETION_ACCEPTANCE', 1, 1, '基建与后勤处、审计法务处、计划财务处并行联合验收签字'),
    (7, 'WF_SETTLEMENT_APPROVAL', '工程结算审定审批流程', 'SETTLEMENT_APPROVAL', 1, 1, '审计法务处初审 → 计划财务处与基建后勤并行复核 → ≥50万分管校领导审定');

INSERT INTO wf_node (definition_id, step_order, node_code, node_name, approval_mode, assignee_roles, min_amount, max_amount, editable_fields) VALUES
    -- 1. 合同会签
    (1, 1, 'CONTRACT_COUNTERSIGN', '业务/审计/财务三方并行会签', 'PARALLEL_ALL', 'ADMIN,AUDIT,FINANCE', NULL, NULL, NULL),
    (1, 2, 'LEADER_FINAL', '分管校领导终审', 'SERIAL', 'LEADER', 500000.00, NULL, NULL),
    -- 2. 变更签证分级会签
    (2, 1, 'COST_ASSESS', '审计法务投控测算核价', 'SERIAL', 'AUDIT', NULL, NULL, 'assessedAmount,needAuditConfirm'),
    (2, 2, 'DEPT_REVIEW', '基建与后勤处审核', 'SERIAL', 'ADMIN', NULL, 100000.00, NULL),
    (2, 2, 'DEPT_FINANCE_SIGN', '基建与财务并行会签（≥10万）', 'PARALLEL_ALL', 'ADMIN,FINANCE', 100000.00, NULL, NULL),
    (2, 3, 'LEADER_FINAL', '分管校领导终审（≥50万）', 'SERIAL', 'LEADER', 500000.00, NULL, NULL),
    -- 3. 资金支付会签
    (3, 1, 'COST_AUDIT', '投控核价与核减复核', 'SERIAL', 'AUDIT', NULL, NULL, 'approvedAmount,deductReason'),
    (3, 2, 'FUND_COUNTERSIGN', '基建处与财务处并行复核', 'PARALLEL_ALL', 'ADMIN,FINANCE', NULL, NULL, 'fundSource'),
    (3, 3, 'LEADER_FINAL', '分管校领导终审（≥50万）', 'SERIAL', 'LEADER', 500000.00, NULL, NULL),
    -- 4. 入校审批
    (4, 1, 'ENTRY_REVIEW', '基建后勤入校核验', 'SERIAL', 'ADMIN', NULL, NULL, NULL),
    -- 5. 施工许可
    (5, 1, 'PERMIT_REVIEW', '基建后勤安全许可签发', 'SERIAL', 'ADMIN', NULL, NULL, NULL),
    -- 6. 竣工联合验收
    (6, 1, 'JOINT_ACCEPTANCE', '基建/审计/财务三方联合验收会签', 'PARALLEL_ALL', 'ADMIN,AUDIT,FINANCE', NULL, NULL, 'conclusion,rectifications'),
    -- 7. 工程结算审定
    (7, 1, 'SETTLEMENT_PRELIM', '审计法务处初审核价', 'SERIAL', 'AUDIT', NULL, NULL, 'prelimAmount,auditFeedback'),
    (7, 2, 'SETTLEMENT_SIGN', '基建与财务审定并行会签', 'PARALLEL_ALL', 'ADMIN,FINANCE', NULL, NULL, 'approvedAmount,retentionRate,retentionDueDate'),
    (7, 3, 'LEADER_FINAL', '分管校领导审定批准（≥50万）', 'SERIAL', 'LEADER', 500000.00, NULL, NULL);

-- ==================== 7. 预置修缮申报、采购、施工过程、在途会签演示数据 ====================
INSERT INTO repair_report
    (id, report_no, title, building_name, location_detail, reporter_dept, reporter_name, reporter_phone,
     estimated_amount, description, route_type, triage_remark, linked_project_id, status, created_at)
VALUES
    (1, 'BX-2026-001', '学生公寓1-4栋空调高峰跳闸及主配电箱老化', '红枫学生公寓1-4栋', '1-4栋一层配电间',
     '学生工作部', '李辅导员', '027-87591101', 30000000.00,
     '夏季空调满负荷运行频发跳闸，电缆温升超标，需整体配电增容改造',
     'FORMAL_PROJECT', '已核实超出零星维修额度，转正式立项改造', 2, 'IN_PROGRESS', '2026-01-20 09:30:00'),
    (2, 'BX-2026-002', '图书馆三楼阅览室消防喷淋管渗水与空调主机老化', '图书馆', '三层东阅览室及屋面机房',
     '图书馆', '陈老师', '027-87591102', 8000000.00,
     '消防主管道锈蚀渗水，中央空调制冷衰减严重，申请纳入暑期升级改造',
     'FORMAL_PROJECT', '已批复校园消防安全专项经费 WH-JF-2026-03', 3, 'IN_PROGRESS', '2026-03-28 14:20:00'),
    (3, 'BX-2026-003', '博学楼208教室投影幕布电机异响', '博学楼', '208智慧教室',
     '信息学部', '张老师', '027-87591103', 3500.00,
     '仍在原施工合同质保期内，建议先核实保修或零星派单',
     'PENDING_TRIAGE', NULL, NULL, 'OPEN', '2026-04-11 10:15:00');

INSERT INTO procurement_record
    (id, proc_no, project_id, title, proc_method, winner_counterparty_id, deal_amount, deal_date, doc_ref, remark, status, created_by, created_at)
VALUES
    (1, 'CG-2026-001', 1, '博学楼智慧教室及管网改造施工公开招标', 'OPEN_TENDER', 1, 10000000.00, '2026-01-08',
     'WH-ZB-2026-001', '已完成公开招标并发布中标通知书', 'CONTRACTED', '林青', '2026-01-08 16:00:00'),
    (2, 'CG-2026-002', 2, '学生公寓配电增容监理服务竞争性磋商', 'COMPETITIVE_NEGOTIATION', 3, 3000000.00, '2026-03-29',
     'WH-CS-2026-002', '磋商成交，已关联草稿监理合同 HT-2026-003', 'COMPLETED', '林青', '2026-03-29 15:30:00'),
    (3, 'CG-2026-003', 3, '图书馆消防暖通改造设计及施工磋商', 'COMPETITIVE_NEGOTIATION', 1, 4200000.00, '2026-04-08',
     'WH-CS-2026-003', '成交结果已登记，待起草正式施工合同', 'COMPLETED', '林青', '2026-04-08 11:00:00');

UPDATE contract_info SET procurement_id = 1 WHERE id = 1;
UPDATE contract_info SET procurement_id = 2 WHERE id = 3;

INSERT INTO site_entry_apply
    (id, apply_no, project_id, contract_id, contractor_name, site_leader, leader_phone, work_location, plan_period,
     work_summary, workers_json, status, applicant, created_at)
VALUES
    (1, 'RX-2026-001', 1, 1, '武汉光谷建工集团有限公司', '刘建国', '13871001122', '博学楼北侧及1-3层教室', '2026-01-15 至 2026-08-30',
     '博学楼智慧教室装修及室外管廊施工人员设备入校',
     '[{"name":"刘建国","gender":"男","idCard":"420111198505121234","trade":"项目经理","phone":"13871001122","plateNo":"鄂A·88K12"},{"name":"王强","gender":"男","idCard":"420106199008233456","trade":"电工(特种作业)","phone":"13971002233","plateNo":"鄂A·66M09"}]',
     'APPROVED', '林青', '2026-01-13 09:00:00');

INSERT INTO site_permit_apply
    (id, permit_no, project_id, contract_id, permit_type, apply_unit, location, hazard_level, plan_start, plan_end,
     leader_name, leader_phone, content, status, applicant, created_at)
VALUES
    (1, 'XK-2026-001', 1, 1, 'START_WORK', '武汉光谷建工集团有限公司', '博学楼及北侧管廊', '正式开工', '2026-01-15', '2026-12-31',
     '刘建国', '13871001122', '施工组织设计、安全交底及入校审批已齐全，申请正式开工', 'APPROVED', '林青', '2026-01-14 10:00:00'),
    (2, 'XK-2026-002', 1, 1, 'HOT_WORK', '武汉光谷建工集团有限公司', '博学楼地下室管廊焊接口', '一级动火（电焊）', '2026-04-12', '2026-04-14',
     '王强', '13971002233', '消防主管道支架电焊作业，已配灭火器及专职安全员旁站', 'PENDING', '林青', '2026-04-11 09:00:00');

-- 为在途的二期付款申请 FK-2026-004 预置一条真实在途会签实例，演示待办中心与会签单
INSERT INTO wf_instance
    (id, instance_no, definition_id, definition_code, biz_type, biz_id, biz_no, title, project_id, amount,
     status, current_step, current_node_name, initiator_id, initiator_name, need_audit_push, audit_push_status, created_at)
VALUES
    (1, 'LC-2026-001', 3, 'WF_PAYMENT_APPLY', 'PAYMENT_APPLY', 4, 'FK-2026-004',
     '博学楼二期进度款支付会签（200.00万元）', 1, 2000000.00,
     'RUNNING', 2, '基建处与财务处并行复核', '1002', '林青（基建科经办）', 1, 'PENDING', '2026-04-10 09:00:00');

UPDATE payment_apply SET wf_instance_id = 1 WHERE id = 4;

INSERT INTO wf_task
    (id, instance_id, node_id, step_order, node_code, node_name, approval_mode, assignee_role, assignee_user_id, assignee_name,
     status, action_comment, editable_fields, read_flag, created_at, handled_at)
VALUES
    (1, 1, 7, 1, 'COST_AUDIT', '投控核价与核减复核', 'SERIAL', 'AUDIT', '1004', '陈默（审计法务处）',
     'APPROVED', '已核对二期计量工程量及监理签章，核定金额 200.00 万元，无核减', 'approvedAmount,deductReason', 1,
     '2026-04-10 09:00:00', '2026-04-10 11:30:00'),
    (2, 1, 8, 2, 'FUND_COUNTERSIGN', '基建处与财务处并行复核', 'PARALLEL_ALL', 'ADMIN', '1001', '周明（基建与后勤处）',
     'PENDING', NULL, 'fundSource', 0, '2026-04-10 11:30:00', NULL),
    (3, 1, 8, 2, 'FUND_COUNTERSIGN', '基建处与财务处并行复核', 'PARALLEL_ALL', 'FINANCE', '1003', '唐静（计划财务处）',
     'PENDING', NULL, 'fundSource', 0, '2026-04-10 11:30:00', NULL);

INSERT INTO wf_cc
    (id, instance_id, biz_type, biz_no, title, sender_name, receiver_role, receiver_user_id, receiver_name, read_flag, created_at)
VALUES
    (1, 1, 'PAYMENT_APPLY', 'FK-2026-004', '博学楼二期进度款支付会签（200.00万元）',
     '林青（基建科经办）', 'LEADER', '1005', '王振华（分管校领导）', 0, '2026-04-10 09:05:00');
