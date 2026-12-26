# 文华学院设施升级管理系统 V2 独立审核

2026-12-25 · 仅在 contract-fund-guard 工作区修改。原 V1 至 V5 脚本、原 8 个测试类及登录页和深红顶栏样式均保留。PM-Lab 未写入。

## P0 资金与审批

- **项目预算**。采购登记原先只比较单笔成交额与总预算。改为锁项目后核算已签、未转签采购及本次增量。转签只释放对应预留，同一结果只允许一次转签，校验项目、成交单位及成交额。经费余额同步扣除未转签预留。
- **审批旁路**。已经关联会签的支付、变更、结算禁止直接核价或审批。登录用户不能在签约流程中修改合同或直接生效，退回或驳回后须重新会签。终审回调与入账、冻结变化、流水处于同一事务。保留未关联流程单据的兼容接口。
- **结算与质保金**。同一合同仅允许一张未驳回的结算。验收必须通过且结论为 PASS。审定金额不能超过合同现价或送审金额，扣留质保金后须覆盖已付及冻结。审定后禁止新增预付、进度及合同调价。申请及实付复核到期日和质保金余额，已返还质保金不重复扣减尾款。
- **登录失败**。前端原来会静默切入演示身份。现仅在服务端认证成功后写入令牌，刷新核验身份，过期时清理令牌。正常运行默认开启强制登录。

## P1 状态、授权与联调

- **并发**。V6 用生成列和唯一索引限制每个业务类型和单据 ID 最多一个运行实例。实例写操作统一先锁实例，再锁任务、沟通及业务行，避免一票否决关闭同轮任务时形成反向等待。撤回先终止流程再处理付款。业务行保持付款单、合同、项目以及结算单、合同的顺序。写入使用 READ COMMITTED，避免 MySQL 等锁后继续读到旧快照。
- **会签字段**。新实例保存模板快照。按核定款额或变更测算绝对值重算后续门槛，变更入账沿用原增减方向。按任务生成顺序保留有效轮次，退回后清理失效的初审值。并行字段冲突时报错，或签只关闭本节点候选任务。付款核减立即释放差额，退回上一步保留当前有效冻结。
- **权限与隐私**。限制跨角色查询、伪造发起人和无关实例访问。项目及合作方新增限管理员和经办人。仅已登录管理员显式请求可查看入校证件，详情只拉取当前单据。非管理员看不到发件箱原文与内部错误。验收关联修缮单须同项目，整改结论不能开通结算或销项。
- **审计模拟**。修复本地消费者要求付款单号、RabbitMQ 发布器不识别 AUDIT_PUSH 的问题。复用既有消息拓扑，按事件 ID 去重，记录模拟接收并同步投递状态。没有接入外部审计系统。
- **页面**。纠正结算流程编码 SETTLEMENT_APPROVAL、会签期间直批按钮、额度提示、角色切换后残留详情、离线误报对账成功及吞错。入校详情可按权限查看证件，竣工验收可关联修缮单。切换岗位成功后重载当前路由，会清空未保存表单。

## 验证

- JDK 21.0.11 和 Maven 3.9.16 执行 `mvn -B clean test`，74 个通过，失败、错误、跳过均为 0。原有 61 个用例通过，新增 13 个强制登录场景使用独立 H2 数据库，覆盖并发、越权、资金、退回、模板快照及模拟投递。
- `pnpm typecheck` 和 `pnpm build` 均退出 0。仓库的 build 命令实际为 `vite build --mode test`，保留 Vite 对未来原生配置加载器的导入兼容警告。
- 重打 JAR 后使用 local、环回地址及随机端口实测。健康检查 200，匿名项目请求 401，登录经办人后跨查管理员待办 403，原 2 份生效合同、12 笔流水对账无差异。验证进程已停止。

## 上线前仍需确认

1. 固定账号、相同密码与岗位快捷切换仅适合演示。正式使用应换为独立身份、项目成员授权及真实岗位分配。切勿关闭强制登录。显式关闭后，匿名演示兼容旧测试，仍允许终止会签后直接生效、模拟提前返还质保金。测试资源保留原匿名环境，强制登录测试单独覆盖。
2. 本轮按一笔采购一次转签、变更测算值作为最终调价绝对值、结算须有审定价执行。若允许拆分采购、测算仅供参考或质保期满另需缺陷确认，应先确认制度和数据模型。
3. 生产库升级前检查 wf_instance 中相同 biz_type、biz_id 有多条 RUNNING 的旧数据，人工核对后再应用 V6。原有实例没有历史模板快照，按原模板继续运行。存量重复结算和采购预留也需核账，不自动冲正。
4. 没有实连 MySQL、Redis 或 RabbitMQ，未重新跑完整浏览器闭环和原九步 HTTP 脚本。H2 并发测试与本地模拟消息不能证明生产环境无死锁或外部审计已接收。

## 手工改动清单

### 后端、迁移和测试

- [src/main/java/com/fundguard/common/auth/AuthContext.java](../src/main/java/com/fundguard/common/auth/AuthContext.java)
- [src/main/java/com/fundguard/common/auth/AuthInterceptor.java](../src/main/java/com/fundguard/common/auth/AuthInterceptor.java)
- [src/main/java/com/fundguard/construction/controller/SiteOperationController.java](../src/main/java/com/fundguard/construction/controller/SiteOperationController.java)
- [src/main/java/com/fundguard/construction/dto/SiteRequests.java](../src/main/java/com/fundguard/construction/dto/SiteRequests.java)
- [src/main/java/com/fundguard/construction/service/SiteOperationService.java](../src/main/java/com/fundguard/construction/service/SiteOperationService.java)
- [src/main/java/com/fundguard/construction/service/SiteWorkflowCallbacks.java](../src/main/java/com/fundguard/construction/service/SiteWorkflowCallbacks.java)
- [src/main/java/com/fundguard/controller/CounterpartyController.java](../src/main/java/com/fundguard/controller/CounterpartyController.java)
- [src/main/java/com/fundguard/controller/OutboxController.java](../src/main/java/com/fundguard/controller/OutboxController.java)
- [src/main/java/com/fundguard/controller/ProjectController.java](../src/main/java/com/fundguard/controller/ProjectController.java)
- [src/main/java/com/fundguard/domain/vo/ContractVO.java](../src/main/java/com/fundguard/domain/vo/ContractVO.java)
- [src/main/java/com/fundguard/mapper/ContractInfoMapper.java](../src/main/java/com/fundguard/mapper/ContractInfoMapper.java)
- [src/main/java/com/fundguard/mapper/PaymentApplyMapper.java](../src/main/java/com/fundguard/mapper/PaymentApplyMapper.java)
- [src/main/java/com/fundguard/mapper/ProjectInfoMapper.java](../src/main/java/com/fundguard/mapper/ProjectInfoMapper.java)
- [src/main/java/com/fundguard/outbox/PaymentEventConsumer.java](../src/main/java/com/fundguard/outbox/PaymentEventConsumer.java)
- [src/main/java/com/fundguard/outbox/RabbitOutboxPublisher.java](../src/main/java/com/fundguard/outbox/RabbitOutboxPublisher.java)
- [src/main/java/com/fundguard/service/AccountQueryService.java](../src/main/java/com/fundguard/service/AccountQueryService.java)
- [src/main/java/com/fundguard/service/CampusWorkflowCallbacks.java](../src/main/java/com/fundguard/service/CampusWorkflowCallbacks.java)
- [src/main/java/com/fundguard/service/Checks.java](../src/main/java/com/fundguard/service/Checks.java)
- [src/main/java/com/fundguard/service/ContractChangeService.java](../src/main/java/com/fundguard/service/ContractChangeService.java)
- [src/main/java/com/fundguard/service/ContractPostingService.java](../src/main/java/com/fundguard/service/ContractPostingService.java)
- [src/main/java/com/fundguard/service/ContractService.java](../src/main/java/com/fundguard/service/ContractService.java)
- [src/main/java/com/fundguard/service/LedgerReconcileService.java](../src/main/java/com/fundguard/service/LedgerReconcileService.java)
- [src/main/java/com/fundguard/service/PaymentApplyService.java](../src/main/java/com/fundguard/service/PaymentApplyService.java)
- [src/main/java/com/fundguard/service/ProcurementService.java](../src/main/java/com/fundguard/service/ProcurementService.java)
- [src/main/java/com/fundguard/service/SettlementService.java](../src/main/java/com/fundguard/service/SettlementService.java)
- [src/main/java/com/fundguard/workflow/dto/WorkflowRequests.java](../src/main/java/com/fundguard/workflow/dto/WorkflowRequests.java)
- [src/main/java/com/fundguard/workflow/entity/WfInstance.java](../src/main/java/com/fundguard/workflow/entity/WfInstance.java)
- [src/main/java/com/fundguard/workflow/port/WorkflowBizCallback.java](../src/main/java/com/fundguard/workflow/port/WorkflowBizCallback.java)
- [src/main/java/com/fundguard/workflow/service/WorkflowEngineService.java](../src/main/java/com/fundguard/workflow/service/WorkflowEngineService.java)
- [src/main/resources/application.yml](../src/main/resources/application.yml)
- [src/main/resources/db/migration/V6__workflow_guards.sql](../src/main/resources/db/migration/V6__workflow_guards.sql)
- [src/test/java/com/fundguard/CampusGuardRegressionTest.java](../src/test/java/com/fundguard/CampusGuardRegressionTest.java)
- [src/test/resources/config/application.properties](../src/test/resources/config/application.properties)

### 前端

- [web/src/layouts/modules/global-header/components/user-avatar.vue](../web/src/layouts/modules/global-header/components/user-avatar.vue)
- [web/src/router/guard/route.ts](../web/src/router/guard/route.ts)
- [web/src/service/api/campus.ts](../web/src/service/api/campus.ts)
- [web/src/service/api/fundGuard.ts](../web/src/service/api/fundGuard.ts)
- [web/src/service/request.ts](../web/src/service/request.ts)
- [web/src/store/modules/auth/index.ts](../web/src/store/modules/auth/index.ts)
- [web/src/store/modules/fundGuard/index.ts](../web/src/store/modules/fundGuard/index.ts)
- [web/src/store/modules/route/index.ts](../web/src/store/modules/route/index.ts)
- [web/src/views/construction/index.vue](../web/src/views/construction/index.vue)
- [web/src/views/contract/change/index.vue](../web/src/views/contract/change/index.vue)
- [web/src/views/contract/list/index.vue](../web/src/views/contract/list/index.vue)
- [web/src/views/flow-manage/index.vue](../web/src/views/flow-manage/index.vue)
- [web/src/views/ledger/index.vue](../web/src/views/ledger/index.vue)
- [web/src/views/login/index.vue](../web/src/views/login/index.vue)
- [web/src/views/pay/contract-pay/index.vue](../web/src/views/pay/contract-pay/index.vue)
- [web/src/views/pay/settlement/index.vue](../web/src/views/pay/settlement/index.vue)
- [web/src/views/todo-center/index.vue](../web/src/views/todo-center/index.vue)

### 构建时重新生成的文件

- [web/src/router/elegant/imports.ts](../web/src/router/elegant/imports.ts)
- [web/src/router/elegant/routes.ts](../web/src/router/elegant/routes.ts)
- [web/src/router/elegant/transform.ts](../web/src/router/elegant/transform.ts)
- [web/src/typings/components.d.ts](../web/src/typings/components.d.ts)
- [web/src/typings/elegant-router.d.ts](../web/src/typings/elegant-router.d.ts)

当前目录没有 Git 元数据。上面单列了构建时更新时间变化的生成文件，未将其计为手工修改。
