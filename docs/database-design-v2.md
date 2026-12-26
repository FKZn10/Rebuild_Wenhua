# 文华学院 · 设施升级管理系统 — 数据库设计说明书（V2 完整版）

> 数据库名：`contract_fund_guard`（MySQL 8.4 / H2 MySQL 模式双兼容，字符集 `utf8mb4`）
> 建表脚本位置：`src/main/resources/db/migration/V1` ~ `V7`（由 Flyway 按版本顺序自动管理）
> 表总数：**22 张业务与基础表** + 1 张 Flyway 版本表 `flyway_schema_history`

---

## 一、3 分钟看懂全部 22 张表（为什么 Navicat 里看着乱？）

Navicat 左侧是按 **A → Z 字母顺序** 排的，会把业务拆散。其实把 22 张表按业务归类，就只有 **5 组**，非常清晰：

1. **核心资金账本（6 张）**：`project_info`（项目预算）、`counterparty`（参建单位）、`contract_info`（合同账本）、`contract_change`（变更签证）、`payment_apply`（付款申请）、`fund_ledger`（资金流水）
2. **修缮立项与结算主线（3 张）**：`repair_report`（修缮报修）、`procurement_record`（采购成交）、`project_settlement`（工程结算）
3. **校内施工过程（3 张）**：`site_entry_apply`（人员入校）、`site_permit_apply`（开工/动火/临水临电许可）、`completion_acceptance`（竣工联合验收）
4. **通用会签审批引擎（6 张，全部以 `wf_` 开头）**：`wf_definition`（流程模板）、`wf_node`（节点规则）、`wf_instance`（流程实例）、`wf_task`（待办任务）、`wf_coordination`（临时沟通协办）、`wf_cc`（抄送）
5. **底层防重与审计保障（4 张）**：`approval_record`（统一审批轨迹）、`business_sequence`（单据发号）、`outbox_event`（发件箱/审计推送）、`processed_event`（消息防重）

### 全业务数据流转关系（ER 逻辑主线）

```mermaid
flowchart LR
  R["repair_report\n修缮申报"] -->|转正式立项| P["project_info\n项目与总预算"]
  P --> PR["procurement_record\n采购成交登记"]
  CP["counterparty\n参建单位"] --> PR
  PR -->|转签合同| C["contract_info\n合同核心账本"]
  P --> C
  CP --> C

  C --> CC["contract_change\n变更签证"]
  C --> SE["site_entry_apply\n入校审批"]
  C --> SP["site_permit_apply\n开工/动火许可"]
  C --> CA["completion_acceptance\n竣工联合验收"]
  CA -->|验收PASS解锁| PS["project_settlement\n工程结算审定"]
  PS -->|回写审定额与质保金| C

  C --> PA["payment_apply\n付款申请单"]
  C --> FL["fund_ledger\n资金流水(只追加)"]
  PA --> FL

  WF["wf_instance / wf_task\n通用会签引擎(6张wf_*)"] -.->|按 biz_type + biz_id 挂载| C
  WF -.-> CC
  WF -.-> PA
  WF -.-> CA
  WF -.-> PS
```

---

## 二、核心设计亮点（读表时最容易疑惑的几个字段）

1. **为什么 `contract_info` 里有 `frozen_amount`（冻结）和 `paid_amount`（已付）两个字段？**
   - 经办人一提交付款申请，系统就先把钱记进 `frozen_amount`（占住额度，防止并发超付）；等审批通过、财务真正打款后，再把金额从 `frozen_amount` 挪到 `paid_amount`。
   - 数据库层直接加了物理防线：`CHECK (paid_amount + frozen_amount <= current_amount)`。
2. **为什么有 `fund_ledger`（流水表）还要在 `contract_info` 存余额？**
   - `contract_info` 是**当前余额快照**（查询快），`fund_ledger` 是**只追加、不修改的明细账本**（每笔记录 `before_*` 和 `after_*`）。系统提供 `/api/v1/ledgers/reconcile` 逐笔重放流水与余额核对，保证 **0 误差**。
3. **为什么 `payment_apply` 有 `idempotency_key` 和 `active_invoice_no`？**
   - `idempotency_key`（唯一索引）：防止用户手抖连点两次“提交”扣两次钱。
   - `active_invoice_no`（V3 新增生成列 + 唯一索引）：只有**未驳回、未撤回**的付款单才把发票号映射进来加唯一约束；单据驳回后，同一张真发票可以重新提交，不会卡死。
4. **为什么 `wf_instance` 有 `running_biz_id` 和 `node_snapshot`？**
   - `running_biz_id`（V6 新增生成列 + 唯一索引）：只有 `status = 'RUNNING'` 时才有值，数据库级杜绝同一张合同/付款单并发起出两条会签流程。
   - `node_snapshot`（V6 新增）：发起流程时拍下当时的节点模板快照，后续管理员修改模板不影响已在途的审批。
5. **为什么看不到表外键（`FOREIGN KEY`）？**
   - 工程实践上采用**应用层事务 + 行锁（`FOR UPDATE`）+ 乐观锁 `version`**维护一致性，避免大并发和逻辑删除时的外键锁冲突，同时方便跨库迁移与分表演进。

---

## 三、全 22 张表逐表数据字典

### 模块一：合同与资金核心账本（6 张）

#### 1. `project_info` — 工程项目与总预算
- **作用**：项目主档、总预算红线与经费台账来源。
- **唯一约束 / 校验**：`uk_project_code(project_code)`；`budget_amount / contracted_amount / paid_amount >= 0`。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 项目主键（自增） |
| `project_code` | VARCHAR(32) | 是 | 项目编码（如 `XM-2026-001`） |
| `project_name` | VARCHAR(150) | 是 | 工程名称 |
| `budget_amount` | DECIMAL(18,2) | 是 | 项目总预算（元） |
| `contracted_amount` | DECIMAL(18,2) | 是 | 已签非草稿合同金额合计 |
| `paid_amount` | DECIMAL(18,2) | 是 | 项目累计实付（不含冻结） |
| `manager_name` | VARCHAR(64) | 是 | 项目负责人 |
| `status` | VARCHAR(20) | 是 | 项目状态（`ACTIVE` 等） |
| `fund_code` | VARCHAR(32) | 否 | 经费编号（如 `WH-JF-2026-01`） |
| `fund_name` | VARCHAR(120) | 否 | 经费名称 |
| `fund_year` | INT | 是 | 预算年度（默认 `2026`） |
| `fund_source` | VARCHAR(32) | 是 | 资金来源：`FISCAL` 财政拨款 / `SELF_FUNDED` 学校自筹 |
| `building_name` | VARCHAR(64) | 否 | 所属楼栋（博学楼、图书馆等） |
| `repair_id` | BIGINT | 否 | 来源修缮申报单 ID（关联 `repair_report.id`） |
| `version` | INT | 是 | 乐观锁版本号 |
| `deleted` | TINYINT | 是 | 逻辑删除标记（`0` 正常 / `1` 已删） |
| `created_at / updated_at` | DATETIME | 是 | 创建时间 / 更新时间 |

---

#### 2. `counterparty` — 参建单位（合作方）
- **作用**：维护施工、供货、监理、设计四类校外参建单位及收款银行信息。
- **唯一约束**：`uk_counterparty_credit_code(credit_code)`。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 合作方主键 |
| `credit_code` | VARCHAR(18) | 是 | 统一社会信用代码 |
| `company_name` | VARCHAR(150) | 是 | 企业全称 |
| `party_type` | VARCHAR(20) | 是 | 类别：`CONTRACTOR` 施工 / `SUPPLIER` 供货 / `SUPERVISOR` 监理 / `DESIGN` 设计 |
| `bank_name` | VARCHAR(128) | 否 | 开户银行 |
| `bank_account` | VARCHAR(64) | 否 | 银行账号（文本保存，保留前导零） |
| `contact_name / contact_phone` | VARCHAR | 否 | 联系人 / 联系电话 |
| `status` | VARCHAR(20) | 是 | 启用状态（`ACTIVE`） |
| `deleted` | TINYINT | 是 | 逻辑删除标记 |
| `created_at / updated_at` | DATETIME | 是 | 创建时间 / 更新时间 |

---

#### 3. `contract_info` — 合同资金核心账本
- **作用**：全系统最核心的资金控制账本，记录合同原价、现价、冻结、实付、最高支付比例及结算/质保金信息。
- **约束与索引**：
  - `uk_contract_no(contract_no)`
  - `CHECK (current_amount = original_amount + change_amount)`
  - `CHECK (paid_amount + frozen_amount <= current_amount)`
  - `CHECK (max_pay_ratio > 0 AND max_pay_ratio <= 100)`
  - 联合索引 `(project_id, status)`、`(counterparty_id, status)`

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 合同主键 |
| `contract_no` | VARCHAR(32) | 是 | 合同编号（如 `HT-2026-001`） |
| `contract_name` | VARCHAR(150) | 是 | 合同名称 |
| `project_id` | BIGINT | 是 | 所属项目（关联 `project_info.id`） |
| `counterparty_id` | BIGINT | 是 | 签约单位（关联 `counterparty.id`） |
| `parent_contract_id` | BIGINT | 否 | 主合同 ID（补充协议时填写） |
| `procurement_id` | BIGINT | 否 | 关联采购成交单（关联 `procurement_record.id`） |
| `original_amount` | DECIMAL(18,2) | 是 | 合同原始金额 |
| `change_amount` | DECIMAL(18,2) | 是 | 累计已生效变更净额（核减为负） |
| `current_amount` | DECIMAL(18,2) | 是 | 合同现价（= 原始金额 + 累计变更） |
| `frozen_amount` | DECIMAL(18,2) | 是 | 在途冻结金额（已申请未打款） |
| `paid_amount` | DECIMAL(18,2) | 是 | 财务累计实付金额 |
| `max_pay_ratio` | DECIMAL(5,2) | 是 | 最高支付比例（%，如 `85.00`） |
| `settled_amount` | DECIMAL(18,2) | 否 | 工程结算审定造价（审定后回填） |
| `retention_amount` | DECIMAL(18,2) | 是 | 预留质保金金额 |
| `retention_due_date` | DATE | 否 | 质保金到期日（到期后方可返还） |
| `sign_date / start_date / end_date` | DATE | 否 | 签约日 / 履约起止日 |
| `status` | VARCHAR(20) | 是 | `DRAFT` 草稿 / `ACTIVE` 履约中 / `COMPLETED` 已完工 / `TERMINATED` 终止 |
| `need_audit_push / audit_push_status` | TINYINT / VARCHAR | 是 | 是否推审计 / 推送状态（`NONE/PENDING/SENT/FAILED`） |
| `wf_instance_id` | BIGINT | 否 | 关联合同会签流程实例（`wf_instance.id`） |
| `version / created_by / deleted` | INT / VARCHAR / TINYINT | 是 | 乐观锁 / 登记人 / 逻辑删除 |

---

#### 4. `contract_change` — 合同变更签证与金额快照
- **作用**：记录合同增补、现场签证、核减申请，留存变更前后金额快照。
- **约束与索引**：`uk_change_no(change_no)`；`CHECK (after_amount = before_amount + change_amount)`；索引 `(contract_id, status, created_at)`。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 变更主键 |
| `change_no` | VARCHAR(32) | 是 | 变更单号（如 `BG-2026-001`） |
| `contract_id` | BIGINT | 是 | 所属合同（`contract_info.id`） |
| `change_type` | VARCHAR(20) | 是 | `VISA` 现场签证 / `SUPPLEMENT` 补充协议 / `DEDUCT` 核减 |
| `change_amount` | DECIMAL(18,2) | 是 | 本次变更额（核减为负数） |
| `before_amount / after_amount` | DECIMAL(18,2) | 是 | 变更前 / 变更后合同现价快照 |
| `is_price_visa` | TINYINT | 是 | 是否价格签证（`1` 是 / `0` 否） |
| `assessed_amount` | DECIMAL(18,2) | 否 | 投控核定测算金额 |
| `need_audit_confirm` | TINYINT | 是 | 是否需审计审定 |
| `reason` | VARCHAR(500) | 是 | 变更原因及依据 |
| `status` | VARCHAR(20) | 是 | `PENDING` 审批中 / `APPROVED` 已生效 / `REJECTED` 已驳回 |
| `wf_instance_id` | BIGINT | 否 | 关联变更会签流程实例 |
| `applicant / approver / approved_at` | VARCHAR / DATETIME | 否 | 经办人 / 审批人 / 审批时间 |
| `version` | INT | 是 | 乐观锁版本 |

---

#### 5. `payment_apply` — 合同付款申请单
- **作用**：记录预付款、进度款、结算尾款、质保金返还申请，支持幂等提交、发票查重、投控部分核减与财务拨付凭证登记。
- **约束与索引**：
  - `uk_payment_apply_no(apply_no)`、`uk_payment_idem_key(idempotency_key)`
  - `uk_payment_active_invoice(active_invoice_no)`（V3 生成列唯一索引，防止有效单据一票多付）
  - `CHECK (apply_amount > 0)`
  - 索引 `(contract_id, status)`、`(project_id, status, created_at)`、`(counterparty_id, status)`

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 付款单主键 |
| `apply_no` | VARCHAR(32) | 是 | 付款单号（如 `FK-2026-001`） |
| `idempotency_key` | VARCHAR(64) | 是 | 幂等防重键 |
| `contract_id / project_id / counterparty_id` | BIGINT | 是 | 所属合同 / 项目 / 收款单位 |
| `pay_stage` | VARCHAR(20) | 是 | 阶段：`ADVANCE` 预付 / `PROGRESS` 进度 / `SETTLEMENT` 结算 / `RETENTION` 质保金 |
| `apply_amount` | DECIMAL(18,2) | 是 | 原始申请金额 |
| `approved_amount` | DECIMAL(18,2) | 否 | 投控核定金额（默认等于申请额；部分核减时调低） |
| `deduct_amount / deduct_reason` | DECIMAL / VARCHAR | 否 | 本次核减金额 / 核减理由 |
| `invoice_no / active_invoice_no` | VARCHAR(64) | 否 | 发票号 / 有效单据发票生成列 |
| `fund_source / is_settlement` | VARCHAR / TINYINT | 是 | 资金来源 / 是否结算款标记 |
| `need_audit_push / audit_push_status` | TINYINT / VARCHAR | 是 | 审计推送标记与状态 |
| `status` | VARCHAR(20) | 是 | `PENDING` / `APPROVED` / `PAID` / `REJECTED` / `WITHDRAWN` |
| `wf_instance_id` | BIGINT | 否 | 关联付款会签流程实例 |
| `applicant / approver / approve_remark` | VARCHAR | 否 | 申请人 / 审批人 / 审批意见 |
| `approved_at / paid_at / voucher_no` | DATETIME / VARCHAR | 否 | 审批时间 / 实付时间 / 财务凭证号（如 `PZ-202603-001`） |
| `version` | INT | 是 | 乐观锁版本 |

---

#### 6. `fund_ledger` — 合同资金流水（只追加）
- **作用**：记录每一笔改变合同金额、冻结额或实付额的动作，供全库实时对账核验。
- **约束与索引**：`uk_ledger_no(ledger_no)`；索引 `(contract_id, created_at)`、`(biz_type, biz_no)`。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id` | BIGINT | 是 | 流水主键（严格递增用于回放排序） |
| `ledger_no` | VARCHAR(32) | 是 | 流水号（如 `LS-2026-001`） |
| `project_id / contract_id` | BIGINT | 是 | 所属项目 / 所属合同 |
| `biz_type` | VARCHAR(30) | 是 | 动作：`CONTRACT_SIGN` / `CHANGE_APPROVE` / `PAY_FREEZE` / `PAY_APPROVE` / `PAY_UNFREEZE` / `PAY_SETTLE` |
| `biz_no` | VARCHAR(32) | 是 | 关联业务单号（合同/变更/付款单号） |
| `delta_amount` | DECIMAL(18,2) | 是 | 本次变动金额（审批通过不移款记 `0.00`） |
| `before_frozen / after_frozen` | DECIMAL(18,2) | 是 | 记账前 / 记账后冻结额 |
| `before_paid / after_paid` | DECIMAL(18,2) | 是 | 记账前 / 记账后累计实付 |
| `before_available / after_available` | DECIMAL(18,2) | 是 | 记账前 / 记账后可用余额 |
| `operator / remark / created_at` | VARCHAR / DATETIME | 是 | 经办人 / 摘要 / 入账时间 |

---

### 模块二：高校修缮立项、采购与结算（3 张）

#### 7. `repair_report` — 校园修缮与设施升级申报
- **作用**：业务源头，院系/后勤发起报修，基建处核实后分流为「保修返修 / 零星维修 / 正式立项」，验收后销项闭环。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / report_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 报修单号（`BX-2026-001`） |
| `title / building_name / location_detail` | VARCHAR | 是/否 | 事项名称 / 所属楼栋 / 具体部位 |
| `reporter_dept / reporter_name / reporter_phone` | VARCHAR | 是/否 | 申报院系部门 / 联系人 / 电话 |
| `estimated_amount / description` | DECIMAL / VARCHAR | 是 | 估算金额 / 隐患或升级描述 |
| `route_type` | VARCHAR(24) | 是 | `PENDING_TRIAGE` 待分流 / `WARRANTY` 保修 / `MINOR_REPAIR` 零星 / `FORMAL_PROJECT` 正式立项 |
| `triage_remark` | VARCHAR(500) | 否 | 分流核实说明 |
| `linked_contract_id / linked_project_id` | BIGINT | 否 | 关联保修合同 / 转正式立项生成的项目 ID |
| `status / close_remark / closed_at` | VARCHAR / VARCHAR / DATETIME | 是/否 | `OPEN` 待处理 / `IN_PROGRESS` 实施中 / `CLOSED` 已销项 / 销项与完工复验确认说明（V7 新增） / 销项时间 |

---

#### 8. `procurement_record` — 校内采购结果登记
- **作用**：衔接立项与合同，登记中标/磋商结果并预占项目预算，限制同一采购结果只能转签一次合同。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / proc_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 采购编号（`CG-2026-001`） |
| `project_id` | BIGINT | 是 | 所属项目（`project_info.id`） |
| `title / proc_method` | VARCHAR | 是 | 采购名称 / 方式（公开招标 `OPEN_TENDER`、竞争性磋商 `COMPETITIVE_NEGOTIATION`、框架协议 `FRAMEWORK`、直接采购 `DIRECT`） |
| `winner_counterparty_id` | BIGINT | 是 | 中标单位（`counterparty.id`） |
| `deal_amount / deal_date` | DECIMAL / DATE | 是 | 成交金额（>0）/ 成交日期 |
| `doc_ref / remark` | VARCHAR | 否 | 中标通知书文号 / 备注 |
| `status / created_by` | VARCHAR | 是 | `COMPLETED` 已成交未转签 / `CONTRACTED` 已签合同 / 经办人 |

---

#### 9. `project_settlement` — 工程结算送审与审定
- **作用**：竣工联合验收 `PASS` 后发起，管理送审造价、初审、推送审计、最终审定与质保金预留。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / settlement_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 结算单号（`JS-2026-001`） |
| `project_id / contract_id / acceptance_id` | BIGINT | 是/否 | 所属项目 / 合同 / 关联竣工验收单 |
| `submitted_amount / prelim_amount / approved_amount` | DECIMAL(18,2) | 是/否 | 送审造价 / 初审核价 / 最终审定造价 |
| `retention_rate / retention_amount / retention_due_date` | DECIMAL / DATE | 是/否 | 质保金比例（默认 3%）/ 质保金额 / 到期日 |
| `audit_feedback / need_audit_push / audit_push_status` | VARCHAR / TINYINT | 否/是 | 审计反馈 / 是否推审计 / 推送状态 |
| `status` | VARCHAR(20) | 是 | `SUBMITTED` / `PRELIM_DONE` / `AUDIT_SENT` / `APPROVED` / `REJECTED` |
| `wf_instance_id / applicant / approved_at` | BIGINT / VARCHAR / DATETIME | 否/是 | 关联审批流程 / 经办人 / 审定时间 |

---

### 模块三：校内施工过程管理（3 张）

#### 10. `site_entry_apply` — 施工入校审批与人员车辆报备
- **作用**：管施工单位进校报备（替代日常打卡），身份证号按权限脱敏展示。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / apply_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 入校单号（`RX-2026-001`） |
| `project_id / contract_id` | BIGINT | 是 | 所属项目 / 关联合同 |
| `contractor_name / site_leader / leader_phone` | VARCHAR | 是 | 施工单位 / 现场负责人 / 联系电话 |
| `work_location / plan_period / work_summary` | VARCHAR | 是 | 施工地点 / 施工周期 / 内容概述 |
| `workers_json` | TEXT | 是 | 入校人员与车牌 JSON（默认脱敏身份证，仅管理员可单条明文核验） |
| `status / wf_instance_id / applicant` | VARCHAR / BIGINT | 是/否 | `PENDING/APPROVED/REJECTED` / 关联流程 / 申报人 |

---

#### 11. `site_permit_apply` — 开工、动火及临水临电许可
- **作用**：校园施工安全红线审批（开工报审、电焊动火、临水临电接驳）。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / permit_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 许可单号（`XK-2026-001`） |
| `project_id / contract_id` | BIGINT | 是 | 所属项目 / 关联合同 |
| `permit_type` | VARCHAR(24) | 是 | `START_WORK` 开工 / `HOT_WORK` 动火 / `TEMP_POWER_WATER` 临水临电 |
| `apply_unit / location / hazard_level` | VARCHAR | 是/否 | 申请单位 / 作业地点 / 风险或动火级别 |
| `plan_start / plan_end` | DATE | 是/否 | 计划起止日期 |
| `leader_name / leader_phone / content` | VARCHAR | 是 | 作业负责人 / 电话 / 安全措施说明 |
| `status / wf_instance_id / applicant` | VARCHAR / BIGINT | 是/否 | 审批状态 / 关联流程 / 申请人 |

---

#### 12. `completion_acceptance` — 工程竣工联合验收与隐患销项
- **作用**：基建、审计、财务三方联合验收会签；只有 `status = APPROVED` 且 `conclusion = PASS` 才能发起结算和修缮销项。

| 字段名 | 类型 | 必填 | 中文说明 |
| --- | --- | --- | --- |
| `id / acceptance_no` | BIGINT / VARCHAR(32) | 是 | 主键 / 验收单号（`YS-2026-001`） |
| `project_id / contract_id / repair_id` | BIGINT | 是/否 | 所属项目 / 合同 / 关联修缮单 |
| `acceptance_date / scope_summary / rectifications` | DATE / VARCHAR | 是/否 | 验收日期 / 验收范围 / 整改及复验记录 |
| `conclusion` | VARCHAR(20) | 是 | `PENDING` 待验 / `PASS` 合格 / `RECTIFY` 需整改 |
| `hazard_closed` | TINYINT | 是 | 原修缮隐患是否已销项（`0` 未销 / `1` 已销） |
| `status / wf_instance_id / applicant` | VARCHAR / BIGINT | 是/否 | 审批状态 / 关联流程 / 经办人 |

---

### 模块四：通用会签与审批引擎（6 张 `wf_*`）

#### 13. `wf_definition` — 流程模板定义
- **作用**：预置 7 套高校标准模板（合同会签、变更分级、资金支付、入校、许可、竣工验收、工程结算）。
- **核心字段**：`id`、`code`（唯一编码如 `WF_PAYMENT_APPLY`）、`name`、`biz_type`、`version`、`active`（启用标记）、`description`。

#### 14. `wf_node` — 流程节点与金额路由规则
- **作用**：定义每个模板的审批步骤、审批方式、参与角色、金额门槛与节点可填字段白名单。
- **核心字段**：`definition_id`、`step_order`（步骤号）、`node_code`、`node_name`、`approval_mode`（`SERIAL` 串行 / `PARALLEL_ALL` 并行全签 / `OR_ANY` 或签）、`assignee_roles`（如 `ADMIN,AUDIT,FINANCE`）、`min_amount / max_amount`（金额分流区间，如 `10万 / 50万`）、`editable_fields`（允许该节点填写的业务字段白名单）、`allow_coordination`、`allow_return`。

#### 15. `wf_instance` — 流程运行实例
- **作用**：每一笔正在走或已走完的审批单据对应一条实例记录。
- **核心字段**：`instance_no`（如 `LC-2026-001`）、`definition_id / definition_code`、`biz_type / biz_id / biz_no`（挂载到具体业务单据）、`title`、`project_id`、`amount / initial_amount`（当前有效金额/发起金额）、`status`（`RUNNING/APPROVED/REJECTED/RETURNED/WITHDRAWN/VOIDED`）、`current_step / current_node_name`、`initiator_id / initiator_name`、`need_audit_push / audit_push_status`、`node_snapshot`（V6 节点模板快照 JSON）、`running_biz_id`（V6 生成列 + 唯一索引 `uk_wf_running_biz`，防同一单据并发重起流程）。

#### 16. `wf_task` — 待办与会签任务
- **作用**：流程流转到某步骤时，为每个目标角色生成一条待办；多人并行会签时一人一条，全部通过才进入下一步。
- **核心字段**：`instance_id`、`node_id`、`step_order`、`node_code / node_name`、`approval_mode`、`assignee_role`、`assignee_user_id / assignee_name`、`status`（`PENDING` 待办 / `COMMUNICATING` 沟通挂起中 / `APPROVED` / `REJECTED` / `RETURNED` / `CANCELED`）、`action_comment`（审批意见）、`editable_fields`、`field_payload`（节点填写的字段 JSON）、`read_flag`、`handled_at`。

#### 17. `wf_coordination` — 临时沟通协办（待反馈 / 已反馈）
- **作用**：审批人遇疑点可随时向其他处室发起征询，主待办挂起为 `COMMUNICATING`，全部协办人回复后自动解挂。
- **核心字段**：`instance_id`、`parent_task_id`（发起沟通的主任务）、`biz_no / title`、`requester_user_id / requester_name`、`target_role / target_user_id / target_name`、`request_comment`（征询内容）、`feedback_comment`（反馈意见）、`status`（`PENDING/REPLIED/CANCELED`）、`replied_at`。

#### 18. `wf_cc` — 流程抄送记录
- **作用**：只读知会相关领导或处室（不阻塞审批主线）。
- **核心字段**：`instance_id`、`biz_type / biz_no / title`、`sender_name`、`receiver_role / receiver_user_id / receiver_name`、`read_flag`（是否已阅）、`read_at`。

---

### 模块五：统一轨迹、并发发号与异步防重（4 张）

#### 19. `approval_record` — 统一审批轨迹
- **作用**：把业务单据操作和流程审批每一步统一沉淀为不可篡改的留痕时间线。
- **核心字段**：`biz_type`、`biz_id`、`biz_no`、`action`（`SUBMIT/APPROVE/REJECT/RETURN/WITHDRAW/PAY/COMMUNICATE/FEEDBACK/VOID`）、`from_status`、`to_status`、`operator`、`comment`、`created_at`。

#### 20. `business_sequence` — 业务单据发号表
- **作用**：用行锁协调 10 种业务编号自增（`FK/LS/PZ/BX/CG/RX/XK/YS/JS/LC`），和业务事务同提交同回滚。
- **核心字段**：`kind`（主键，前缀编码）、`last_no`（当前最新单号）。

#### 21. `outbox_event` — 本地事务发件箱
- **作用**：与业务写入在同一事务内落库，负责付款事件与 `AUDIT_PUSH` 审计推送事件的异步投递、指数退避重试及死信记录。
- **核心字段**：`event_id`（唯一）、`aggregate_type / aggregate_id`、`event_type`、`payload`（JSON）、`status`（`NEW/RETRY/SENT/DEAD`）、`retry_count`、`next_retry_at`、`last_error`、`sent_at`。

#### 22. `processed_event` — 消息消费幂等去重表
- **作用**：消费者处理完事件后记一条唯一 `event_id`，防止 MQ 重复投递导致重复消费。
- **核心字段**：`event_id`（唯一）、`event_type`、`consumer_name`、`processed_at`。
