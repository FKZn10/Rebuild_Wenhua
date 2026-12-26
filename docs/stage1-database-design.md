# 阶段一数据库设计与逐笔对账

先看施工合同 `HT-2026-001`。原合同 1,000 万元，签证增补 150 万元，已实付 400 万元，另有 200 万元待审批。账面可用额为 **1,150 − 400 − 200 = 550 万元**。要解释每个数字，从合同查当前值，从资金流水查变化经过，从审批记录查经办人和原因。

## 1. 表之间如何关联

以下是 [V1 建表脚本](../src/main/resources/db/migration/V1__init_schema.sql) 中的逻辑关系。所有表以自增的 `id` 为主键。当前未声明物理外键，数据库能约束单行金额与唯一键，跨表的一致性要由后续业务事务维护。阶段一用[集成测试](../src/test/java/com/fundguard/SchemaAndSeedIntegrityTest.java)核对示例账本。

```mermaid
erDiagram
    project_info ||--o{ contract_info : project_id
    counterparty ||--o{ contract_info : counterparty_id
    contract_info ||--o{ contract_change : contract_id
    contract_info ||--o{ payment_apply : contract_id
    project_info ||--o{ payment_apply : project_id
    counterparty ||--o{ payment_apply : counterparty_id
    project_info ||--o{ fund_ledger : project_id
    contract_info ||--o{ fund_ledger : contract_id
    contract_change |o..o{ approval_record : "CONTRACT_CHANGE"
    payment_apply |o..o{ approval_record : "PAYMENT_APPLY"
    payment_apply |o..o{ outbox_event : "PAYMENT_APPLY"
```

- 付款申请保存项目和合作方 ID，便于按项目查待办、按收款方查申请。写入时两者必须与所属合同匹配。
- 一条审批记录通过 `(biz_type, biz_id)` 指向一张单据。变更单 1 和付款单 1 的主键相同，单查 `biz_id=1` 会混入两条审批路径。
- 发件箱按 `(aggregate_type, aggregate_id)` 关联业务对象，图中展示了示例数据里的付款事件。流水的 `biz_type` 表示动作，`biz_no` 标识触发它的业务单据。

## 2. 八张表与索引查询路径

表中列出全部联合索引，列顺序与建表脚本一致。唯一键适合按完整业务编号直接定位记录。项目、合作方和合同有 `deleted` 逻辑删除标记，删除后原编号仍受唯一约束。

| 表 | 保存什么 | 唯一键 | 联合索引的查询路径 |
| --- | --- | --- | --- |
| `project_info` | 项目预算、签约合计、累计实付 | `project_code` | 无联合索引，按项目编码或主键定位 |
| `counterparty` | 合作方身份、联系方式和银行账户 | `credit_code` | 无联合索引，按信用代码或主键定位 |
| `contract_info` | 合同原额、累计变更、当前金额、冻结、实付和支付比例 | `contract_no` | `idx_contract_project_status (project_id, status)` 查项目台账。`idx_contract_counterparty_status (counterparty_id, status)` 查某单位履约合同 |
| `contract_change` | 单次调增或调减、审批状态及金额快照 | `change_no` | `idx_change_contract_status (contract_id, status, created_at)` 查合同在指定时段通过的变更 |
| `payment_apply` | 单笔申请、审批结果、发票和付款凭证 | `apply_no`、`idempotency_key` 分别唯一 | `idx_payment_contract_status (contract_id, status)` 查合同申请。`idx_payment_project_status_time (project_id, status, created_at)` 查项目时段待办。`idx_payment_counterparty_status (counterparty_id, status)` 查收款方记录 |
| `fund_ledger` | 每个资金动作的前后余额，只追加 | `ledger_no` | `idx_ledger_contract_time (contract_id, created_at)` 按合同回放。`idx_ledger_biz (biz_type, biz_no)` 定位单据的某种动作 |
| `approval_record` | 单据状态迁移、操作人、意见和时间 | 仅主键 | `idx_approval_biz (biz_type, biz_id, created_at)` 按类型和主键还原审批经过 |
| `outbox_event` | 待发送事件、重试次数和最近错误 | `event_id` | `idx_outbox_status_retry (status, next_retry_at)` 按状态找已到重试时间的事件 |

以项目待办为例，前两列做等值过滤，第三列限定时间范围。只按 `status` 查全库时，不能指望它具有同样的定位效率。可在查询前加 `EXPLAIN` 检查实际执行计划，少量示例行也可能触发全表扫描。

```sql
SELECT apply_no, apply_amount, created_at
FROM payment_apply
WHERE project_id = 1 AND status = 'PENDING'
  AND created_at >= '2026-04-01' AND created_at < '2026-05-01'
ORDER BY created_at, id;
```

## 3. 资金守恒与汇总口径

金额在数据库用 `DECIMAL(18,2)` 存元，在 Java 用 `BigDecimal` 计算。变更净额可为负。`max_pay_ratio` 中的 `85.00` 表示 85%。

```text
合同现额 current_amount = original_amount + change_amount
账面可用 available = current_amount - paid_amount - frozen_amount
合同现额 = 冻结 + 实付 + 账面可用
单次变更 after_amount = before_amount + change_amount
项目签约 contracted_amount = Σ 非 DRAFT 合同的 current_amount
项目实付 paid_amount = Σ 非 DRAFT 合同的 paid_amount
```

**单行检查。** 合同的原额、现额、冻结和实付均非负，冻结与实付之和不能超过现额。变更前后金额非负且差额必须等于本次变更，付款申请金额严格大于零。数据库还限制最高支付比例在 `(0, 100]` 内。

**账面余额与支付上限。** 若后续业务按最高支付比例控制累计实付和冻结，施工合同的上限为 1,150 × 85% = 977.5 万元。扣除 400 万元实付和 200 万元冻结，还可申请 377.5 万元。流水中的 550 万元仍表示账面可用，阶段一尚未实现比例拦截。

**跨表核对。** 项目汇总需保留只有草稿的项目。使用 `LEFT JOIN` 时把 `status <> 'DRAFT'` 写在 `ON` 条件中，无签约合同时用 `COALESCE(SUM(...), 0)` 得到零。下面是 [V2 种子数据](../src/main/resources/db/migration/V2__seed_demo_data.sql) 的期末值，单位均为万元。

| 项目 | 合同 | 现额 | 冻结 | 实付 | 账面可用 | 项目签约 / 实付 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 市政道路改造工程 | HT-2026-001 施工 | 1,150 | 200 | 400 | 550 | 两份合同合计 1,650 / 500 |
| 市政道路改造工程 | HT-2026-002 钢材 | 500 | 0 | 100 | 400 | 已计入上行 |
| 智慧产业园二期 | HT-2026-003 监理草稿 | 300（拟签） | 0 | 0 | 未签约，无流水 | 0 / 0 |

## 4. 逐笔回放 12 条种子流水

先按合同分组，再按 `created_at, id` 升序读取。同秒写入的记录用主键确定先后顺序。下表金额为万元，编号省略中间的 `-2026-`，每格箭头左侧为记账前，右侧为记账后。

| 合同 | 流水 | 单据与动作 | 动作额 | 冻结 | 实付 | 账面可用 |
| --- | --- | --- | ---: | ---: | ---: | ---: |
| HT001 | LS001 | HT001 签约 | 1,000 | 0 → 0 | 0 → 0 | 0 → 1,000 |
| HT001 | LS003 | BG001 变更生效 | +150 | 0 → 0 | 0 → 0 | 1,000 → 1,150 |
| HT001 | LS004 | FK001 提交冻结 | 400 | 0 → 400 | 0 → 0 | 1,150 → 750 |
| HT001 | LS005 | FK001 审批通过 | 0 | 400 → 400 | 0 → 0 | 750 → 750 |
| HT001 | LS006 | FK001 财务实付 | 400 | 400 → 0 | 0 → 400 | 750 → 750 |
| HT001 | LS007 | FK002 提交冻结 | 100 | 0 → 100 | 400 → 400 | 750 → 650 |
| HT001 | LS008 | FK002 驳回释放 | 100 | 100 → 0 | 400 → 400 | 650 → 750 |
| HT001 | LS012 | FK004 再次申请 | 200 | 0 → 200 | 400 → 400 | 750 → 550 |
| HT002 | LS002 | HT002 签约 | 500 | 0 → 0 | 0 → 0 | 0 → 500 |
| HT002 | LS009 | FK003 提交冻结 | 100 | 0 → 100 | 0 → 0 | 500 → 400 |
| HT002 | LS010 | FK003 审批通过 | 0 | 100 → 100 | 0 → 0 | 400 → 400 |
| HT002 | LS011 | FK003 财务实付 | 100 | 100 → 0 | 0 → 100 | 400 → 400 |

为什么实付时可用额不再减少？申请提交时款项已从可用转为冻结。审批通过保留冻结，财务实付才把冻结转为实付。若驳回，冻结回到可用。把 `delta_amount` 直接求和会重复计算同一笔钱。

在 H2 Console 或 MySQL 执行下方查询。逐行核对前一笔的三项 `after_*` 是否等于下一笔的 `before_*`。首笔从零起算，最后一笔应与合同的冻结、实付、账面可用一致。测试还依据动作类型独立计算每笔期末值。

```sql
SELECT contract_id, ledger_no, biz_type, biz_no, delta_amount,
       before_frozen, after_frozen, before_paid, after_paid,
       before_available, after_available
FROM fund_ledger
ORDER BY contract_id, created_at, id;
```

## 5. 提前预留的三个机制

- **`version` 防并发覆盖。** 两人同时读取合同版本 3。首人更新时带上 `WHERE id = ? AND version = 3` 并递增版本，后提交的旧版本更新应影响 0 行。项目、合同、变更和付款实体已有 `@Version` 及乐观锁插件。后续业务要检查影响行数，失败时回滚并重新核算。
- **`idempotency_key` 防重复申请。** 同一次请求超时重试要复用同一键，数据库唯一约束拦住重复行。驳回后重新提交属于新申请，应使用新键。后续接口还需核对请求内容，再决定是否返回已有结果。
- **`outbox_event` 保存待投递的事实。** 后续将付款状态和事件放进同一数据库事务，提交后再由投递进程发送。发送失败可按重试时间重投，消费者按 `event_id` 去重。阶段一只有一条关联付款单 4 的 `NEW` 事件，没有后台发送或消费进程。

## 6. 复核自增主键

V2 显式指定项目、合作方、合同、变更和付款主键，方便按编号查表。`generatedIdsFollowExplicitSeedIds` 先取三张表各自的 `MAX(id)`，再依次省略 `id` 新增项目、合同和付款申请，并按业务编号查回实际主键。

在当前 H2 2.3.232 的 MySQL 模式下，空库迁移后的首次插入分别得到 **3、4、5**，均超过原最大值 **2、3、4**。MySQL 8.0.44 也通过相同测试。无需手工重置序列。事务回滚后行会消失，自增号可能被消耗，所以测试只要求新主键大于原最大值。
