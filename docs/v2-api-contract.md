# 文华学院设施升级管理系统 · V2 全闭环与会签 API 契约

本契约由主线程锁定，供 **后端 A（流程与现场域）**、**后端 B（资金与合约统一算账域）**、**前端 A（流程与现场页面）**、**前端 B（项目、合同与资金页面）** 并行开发严格遵循。

---

## 一、5 个文华学院高校岗位账号（统一密码 `password123`）

| username | userId | role | displayName | dept |
|---|---|---|---|---|
| `admin` | `1001` | `ADMIN` | 周明（基建与后勤处） | 基建与后勤处 |
| `operator` | `1002` | `OPERATOR` | 林青（合同经办） | 基建科 |
| `audit` | `1004` | `AUDIT` | 陈默（审计法务处） | 审计法务处 |
| `finance` | `1003` | `FINANCE` | 唐静（计划财务处） | 计划财务处 |
| `leader` | `1005` | `LEADER` | 王振华（分管校领导） | 校领导办公室 |

- `GET /api/v1/auth/accounts`：返回上述 5 个账号列表（无密码）。

---

## 二、后端 A 独占接口（`com.fundguard.workflow.*` + `com.fundguard.construction.*`）

### 2.1 待办中心与会签流转（`/api/v1/workflows`）
- `GET /api/v1/workflows/definitions`：查询全部流程模板及节点列表 `List<WfDefinitionVO>`（含每个节点的 `stepOrder, nodeCode, nodeName, approvalMode, assigneeRoles, minAmount, maxAmount, editableFields`）。
- `PUT /api/v1/workflows/nodes/{nodeId}`：调整节点配置（`approvalMode, assigneeRoles, minAmount, maxAmount, editableFields`，仅 `ADMIN`）。
- `GET /api/v1/workflows/instances`：流程监控列表（分页，支持 `bizType, status, keyword, projectId`）。
- `GET /api/v1/workflows/instances/{id}`：流程实例详情 `WfInstanceDetailVO`（含 `instance, nodes, tasks, coordinations, ccs`，同时直接支撑正式《文华学院会签单》打印数据）。
- `GET /api/v1/workflows/instances/by-biz`：按 `bizType` + `bizId` 查询最新流程实例详情 `WfInstanceDetailVO`（允许无实例时返回 `null`）。
- `GET /api/v1/workflows/tasks/todo`：当前登录角色（或传 `role` 参数）的**待办流程**（`status IN ('PENDING','COMMUNICATING')`）。
- `GET /api/v1/workflows/tasks/done`：当前角色的**已办流程**（`status IN ('APPROVED','REJECTED','RETURNED')`）。
- `GET /api/v1/workflows/tasks/sent`：当前用户/角色**已发流程**（按 `initiatorId` 或 `ADMIN` 查看全部）。
- `GET /api/v1/workflows/coordinations/pending`：当前角色的**待反馈流程**（`status = 'PENDING'`）。
- `GET /api/v1/workflows/coordinations/done`：当前角色的**已反馈流程**（`status = 'REPLIED'`）。
- `GET /api/v1/workflows/cc`：当前角色的**抄送列表**。
- `POST /api/v1/workflows/cc/{id}/read`：标记抄送已读。
- `POST /api/v1/workflows/tasks/{taskId}/approve`：审批通过（支持节点可填字段！Body: `{ comment, fieldValues?: Record<string, any>, ccRoles?: string[] }`）。
  - 并发末签加锁防重复生成下一步待办；
  - 若当前步骤 `PARALLEL_ALL`，只有该步骤全部必签人 `APPROVED` 后才推进下一步；
  - 若所有步骤完成，状态置 `APPROVED` 并在**同一事务**内回调 `WorkflowBizCallback.onApproved`；若 `needAuditPush = 1`，自动写入一条 `AUDIT_PUSH` Outbox 事件并将 `auditPushStatus = 'PENDING'`。
- `POST /api/v1/workflows/tasks/{taskId}/reject`：驳回 / 一票否决（Body: `{ comment }`）→ 关闭同轮其余待办，状态置 `REJECTED`，同事务回调 `onRejected`。
- `POST /api/v1/workflows/tasks/{taskId}/return`：退回（Body: `{ returnTarget: 'PREVIOUS' | 'INITIATOR', comment }`）：
  - `PREVIOUS`：退回上一节点补资料，回调 `onReturnedToPrevious`（付款保留冻结）；
  - `INITIATOR`：退回发起人重填，关闭当前全部待办，回调 `onReturnedToInitiator`（付款释放冻结）。
- `POST /api/v1/workflows/tasks/{taskId}/communicate`：发起临时沟通会签（Body: `{ targetRoles: string[], comment }`）→ 主任务置 `COMMUNICATING`，为每个目标角色生成 `wf_coordination(PENDING)`。
- `POST /api/v1/workflows/coordinations/{coordId}/reply`：提交沟通反馈（Body: `{ feedbackComment }`）→ 当该主任务下全部沟通项均已 `REPLIED` 时，主任务自动从 `COMMUNICATING` 恢复为 `PENDING`。
- `POST /api/v1/workflows/instances/{id}/void`：管理员流程监控强制作废（Body: `{ comment }`，仅 `ADMIN`）→ 关闭所有未办任务，回调 `onReturnedToInitiator`。
- `POST /api/v1/workflows/instances/{id}/reassign`：管理员更换待办角色/办理人（Body: `{ taskId, targetRole, comment }`，仅 `ADMIN`）。
- `POST /api/v1/workflows/instances/{id}/push-audit`：手动触发/重试审计推送（写 `AUDIT_PUSH` Outbox 事件并更新状态）。

### 2.2 施工过程管理（`/api/v1/site`）
- **入校审批**：
  - `GET /api/v1/site/entries`（按 `projectId, contractId, status, keyword` 查询，人员身份证号默认脱敏如 `420111********1234`，`ADMIN` 可传 `unmask=true` 查看完整）
  - `POST /api/v1/site/entries`（新增并自动启动 `WF_SITE_ENTRY` 审批）
- **开工及作业许可（开工 / 动火 / 临水临电）**：
  - `GET /api/v1/site/permits`（按 `projectId, permitType, status` 查询）
  - `POST /api/v1/site/permits`（新增并自动启动 `WF_SITE_PERMIT` 审批）
- **竣工验收与整改销项**：
  - `GET /api/v1/site/acceptances`（按 `projectId, contractId, status` 查询）
  - `POST /api/v1/site/acceptances`（发起竣工联合验收，自动启动 `WF_COMPLETION_ACCEPTANCE` 三方并行会签）
  - `POST /api/v1/site/acceptances/{id}/close-hazard`（验收通过后标记关联修缮隐患销项）

---

## 三、后端 B 独占接口（资金与合约唯一算账域）

### 3.1 修缮申报与立项分流（`/api/v1/repairs`）
- `GET /api/v1/repairs`（支持 `buildingName, routeType, status, keyword`）
- `POST /api/v1/repairs`（申报修缮/设施升级需求）
- `POST /api/v1/repairs/{id}/triage`（分流处理：Body `{ routeType: 'WARRANTY'|'MINOR_REPAIR'|'FORMAL_PROJECT', triageRemark, linkedContractId?, projectName?, budgetAmount?, fundCode?, fundName?, fundSource?, managerName? }` — 当选 `FORMAL_PROJECT` 时自动创建项目立项并绑定 `linkedProjectId`）
- `POST /api/v1/repairs/{id}/close`（报修人/基建确认问题修复销项）

### 3.2 采购结果登记（`/api/v1/procurements`）
- `GET /api/v1/procurements`（支持 `projectId, procMethod, status, keyword`）
- `POST /api/v1/procurements`（登记校内采购成交结果，校验 `dealAmount <= 项目预算`）

### 3.3 既有项目 / 合作方 / 合同 / 变更 / 支付增强（完全向后兼容既有 49 个单测 + 修复 3 大资金漏洞）
- **项目与经费台账**：
  - `GET /api/v1/projects/budget-ledger`：返回按年度/经费编号汇总的**经费台账**（`projectId, projectCode, projectName, fundYear, fundCode, fundName, fundSource, buildingName, budgetAmount, contractedAmount, appliedAmount, frozenAmount, paidAmount, remainingBudget`）。
  - `GET /api/v1/projects/{id}/budget-details`：下钻返回该项目下的**全部支付明细与合同明细**。
  - `GET /api/v1/projects/{id}/board`：**项目看板**一页聚合接口（返回项目概况、关联修缮单、采购记录、参建单位列表、合同列表、变更列表、支付列表、入校/许可/验收列表、结算列表）。
- **合同管理（补漏洞 1 + 会签 + 补充协议）**：
  - 签约生效（`activate`）与变更增补时，**锁项目行强校验 `project.contractedAmount + delta <= project.budgetAmount`**，超预算返回 `40905`（修复漏洞 1！）；
  - `POST /api/v1/contracts` 支持可选 `parentContractId`, `procurementId`, `needAuditPush`；
  - `POST /api/v1/contracts/{id}/start-sign`：发起**合同并行会签**（启动 `WF_CONTRACT_SIGN`；全员会签通过后在 `WorkflowBizCallback.onApproved` 中自动执行生效并占预算）；保留原 `POST /api/v1/contracts/{id}/activate` 兼容直接生效。
- **变更签证（补漏洞 2 + 分级会签）**：
  - 变更核减提交和生效时，同时校验 `after >= paid + frozen` **且** `paid + frozen <= after * maxPayRatio / 100`（修复漏洞 2！核减若击穿已冻结/已付比例上限直接返回 `40905` 拦截！）；
  - `POST /api/v1/contract-changes` 支持可选 `isPriceVisa, needAuditConfirm, startWorkflow`（当 `startWorkflow = true` 时自动启动 `WF_CONTRACT_CHANGE` 金额分级会签；投控节点可更新 `assessedAmount`）。
- **资金支付申请（补漏洞 2 & 3 + 部分核减释放差额 + 阶段控制）**：
  - **修复漏洞 3（阶段前置拦截）**：
    - 申请 `SETTLEMENT`（结算款）时，校验合同已有已审定的结算单（`settledAmount != null`）或显式通过竣工验收，否则返回 `40904`；
    - 申请 `RETENTION`（质保金）时，校验合同已有 `retentionAmount > 0` 且不超出质保金余额（且仅允许已竣工结算后返还），否则返回 `40904` 拦截，杜绝新合同第一笔付质保金！
  - **修复漏洞 2（财务实付二次复核）**：`settle` 出款前复核最新 `contract.paidAmount + amount <= contract.maxPayAmount()`（`SETTLEMENT` / `RETENTION` 按审定价与质保规则核定）；
  - **部分核减差额释放**：`POST /api/v1/payments/{id}/assess`（或会签投控节点回调）支持核定 `approvedAmount < applyAmount` → 在同一事务将差额 `applyAmount - approvedAmount` 立即从 `contract.frozenAmount` 释放并记一条 `PAY_UNFREEZE` 流水（备注「投控核减释放差额」），保留 `approvedAmount` 待付；
  - `POST /api/v1/payments` 支持可选 `fundSource, isSettlement, needAuditPush, startWorkflow`（当 `startWorkflow = true` 自动启动 `WF_PAYMENT_APPLY` 会签，终审通过后自动推进至 `APPROVED` 待财务出纳实付）。

### 3.4 工程结算台账（`/api/v1/settlements`）
- `GET /api/v1/settlements`（支持 `year, projectId, contractId, status, keyword`）
- `POST /api/v1/settlements`（发起工程结算送审，校验合同存在已通过的竣工验收单，自动启动 `WF_SETTLEMENT_APPROVAL`）
- `POST /api/v1/settlements/{id}/push-audit`（手动推送审计并记 Outbox，支持登记模拟/回执意见）
- `POST /api/v1/settlements/{id}/approve`（审定完成：锁定 `approvedAmount`，计算 `retentionAmount`，回写 `contract_info.settled_amount / retention_amount / retention_due_date`）
