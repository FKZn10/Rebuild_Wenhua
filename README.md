# 高校设施升级与基建资金管控系统

> 面向高校校园设施修缮升级、工程采购签约、多部门会签、现场施工安全验收、工程结算与复式资金对账的全生命周期闭环管理系统。

- **技术栈**：`JDK 21` + `Spring Boot 3.5.16` + `MyBatis-Plus 3.5.12` + `Flyway (V1~V7)` + `MySQL 8.4 / H2` + `Redis 7` + `RabbitMQ 3` + `Vue 3.5` + `TypeScript` + `Vite` + `Naive UI` + `ECharts`
- **业务闭环**：报修申报与分流立项 → 采购预占与参建单位 → 合同多部门并行会签 → 施工入校/作业许可/竣工联合验收 → 变更签证分级审批 → 工程结算与质保金锁控 → 四阶段资金支付（预付/进度/尾款/质保金）→ 只追加复式资金流水与全库 0 误差实时对账。

---

## 一、仓库整体目录与模块分类

```text
.
├── pom.xml                                  # 后端 Maven 构建配置（Spring Boot 3.5.16 / Java 21）
├── docker-compose.yml                       # MySQL 8.0 + Redis 7 + RabbitMQ 3 本地/上云编排
├── src/
│   ├── main/java/com/fundguard/             # 后端核心业务与基础设施（7 大模块包）
│   ├── main/resources/db/migration/         # Flyway 数据库演进迁移脚本（V1 ~ V7）
│   └── test/java/com/fundguard/             # 集成测试、状态机、并发防超付与流程回归测试（9 套）
├── web/                                     # Vue 3 + Naive UI 前端工程
│   ├── packages/                            # 工作区基础包（axios / color / hooks / materials / uno-preset / utils）
│   └── src/views/                           # 6 大业务模块前端页面
├── scripts/                                 # 高校校园全链路演示数据初始化脚本（12 项目 / 14 合同 / 66 笔流水）
└── docs/                                    # 设计规范、数据库说明书、系统操作演示手册与 15 张实拍截图
```

---

## 二、业务功能模块分类（6 大一级模块）

| 序号 | 业务模块 | 对应前端路由 | 核心职责 |
| --- | --- | --- | --- |
| 1 | **工作台与待办会签** | `/home`、`/todo-center` | 校园改造概算/签约/实付/冻结总览；跨部门待办/已办/临时沟通协办/抄送集中办理 |
| 2 | **项目管理** | `/project-manage/{repair,procurement,counterparty,board}` | 修缮申报与分流立项（保修/零星/正式立项）、校内采购预占、参建单位档案、项目全景六页签看板 |
| 3 | **合同管理** | `/contract/{list,change}` | 合同起草与三方并行会签（≥50 万加走分管校领导）、变更签证三级分流（`<10 万 / 10~50 万 / ≥50 万`）与核减防线 |
| 4 | **施工过程管理** | `/construction` | 施工人员车辆入校审批（身份证默认脱敏）、开工/动火/临水临电安全许可、三方竣工联合验收（`PASS` 解锁结算 / `RECTIFY` 拦截） |
| 5 | **资金与结算管理** | `/pay/{contract-pay,budget-ledger,contract-total,settlement,fund-ledger}` | 四阶段资金支付（预付/进度/结算尾款/质保金）、经费台账、工程结算审定与质保金锁控、复式资金流水与全库 0 误差对账 |
| 6 | **流程与消息治理** | `/flow-manage` | 内置 7 套高校基建标准流程模板配置、在途会签监控与 Outbox 审计推送记录 |

---

## 三、后端模块分类（`com.fundguard`）

| 模块包 | 关键类 | 职责说明 |
| --- | --- | --- |
| **基础架构与鉴权** (`common.*`) | `AuthInterceptor`、`JwtTokenService`、`AuthContext`、`AllowedRoles`、`GlobalExceptionHandler`、`MybatisPlusConfig` | 5 岗位 JWT 鉴权（`ADMIN / OPERATOR / AUDIT / FINANCE / LEADER`）、接口角色拦截、统一响应与异常处理、防 MyBatis 一级缓存脏读 |
| **核心领域模型** (`domain.*`、`mapper.*`) | `ProjectInfo`、`ContractInfo`、`ContractChange`、`PaymentApply`、`FundLedger`、`ProjectSettlement`、`RepairReport`、`ProcurementRecord`、`Counterparty` | 全量实体、枚举状态机、请求 DTO、投影 VO 及多表聚合查询 Mapper |
| **立项、合同与账务核心** (`service.*`、`controller.*`) | `RepairReportService`、`ProcurementService`、`RegistryService`、`ContractService`、`ContractChangeService`、`PaymentApplyService`、`PaymentStateMachine`、`PaymentPostingService`、`SettlementService`、`LedgerReconcileService`、`AccountQueryService` | 全链路业务校验、规范化 `FOR UPDATE` 加锁顺序、四阶段支付上限校验、部分核减即时解冻、取消待付解冻及双账 0 误差对账 |
| **高校多部门审批流引擎** (`workflow.*`) | `WorkflowEngineService`、`WorkflowController`、`WorkflowBizCallback`、`WfDefinition`、`WfNode`、`WfInstance`、`WfTask`、`WfCoordination`、`WfCc` | 支持串签、并行全签、或签、金额条件路由、审核回填字段（核定金额/验收结论）、临时沟通挂起与抄送 |
| **校园施工过程模块** (`construction.*`) | `SiteOperationController`、`SiteOperationService`、`SiteWorkflowCallbacks`、`SiteEntryApply`、`SitePermitApply`、`CompletionAcceptance` | 入校人员身份证脱敏与单条按权查明文、动火/临水电/开工许可、竣工联合验收回调解锁 |
| **缓存与分布式防重锁** (`cache.*`、`lock.*`) | `FundCachePort`、`RedisFundCache`、`LocalFundCache`、`PaymentLockPort`、`RedisPaymentLock`、`LocalPaymentLock` | 项目首页缓存与失效控制、付款防重锁（Redis Lua 解锁 / 本地内存锁双模式切换） |
| **事务发件箱与可靠投递** (`outbox.*`) | `OutboxRelayService`、`OutboxPoller`、`RabbitOutboxPublisher`、`LocalOutboxPublisher`、`PaymentEventConsumer` | 业务事务与审计/支付事件同库落盘，支持 RabbitMQ / 本地同步双模式与消费幂等去重 |

---

## 四、前端模块分类（`web/`）

| 目录 | 模块分类 | 说明 |
| --- | --- | --- |
| `web/packages/*` | 基础能力工作区 | 封装 `@sa/axios`、`@sa/color`、`@sa/hooks`、`@sa/materials`、`@sa/uno-preset`、`@sa/utils` |
| `web/src/layouts/` | 校园视觉布局壳 | 高校主题深红渐变顶栏、导航菜单、全局搜索、消息通知与标签栏 |
| `web/src/router/` | 路由与守卫 | 基于 `@elegant-router/vue` 的静态路由定义与登录鉴权守卫 |
| `web/src/service/` | 接口服务层 | 统一封装项目、合同、变更、付款、结算、施工、流程、对账与鉴权 API |
| `web/src/views/home`、`todo-center` | 工作台与待办中心 | 首页驾驶舱、跨部门会签办理与会签单预览 |
| `web/src/views/project-manage/*` | 项目管理模块 | `repair`（修缮申报）、`procurement`（采购登记）、`counterparty`（参建单位）、`board`（项目看板） |
| `web/src/views/contract/*` | 合同管理模块 | `list`（合同会签与台账）、`change`（变更签证） |
| `web/src/views/construction` | 施工过程模块 | 入校报备、开工/动火/临水电许可、竣工联合验收三页签闭环 |
| `web/src/views/pay/*` | 资金与结算模块 | `contract-pay`（资金支付）、`budget-ledger`（经费台账）、`contract-total`（资金一览）、`settlement`（工程结算）、`fund-ledger`（复式对账） |
| `web/src/views/flow-manage` | 流程治理模块 | 7 套流程模板、在途流程监控与 Outbox 投递台账 |

---

## 五、数据库模块分类（5 大数据域 · 22 张表）

通过 Flyway 脚本 `src/main/resources/db/migration/V1__init_schema.sql` ~ `V7__repair_close_remark.sql` 自动演进，同时兼容 MySQL 8.4 与 H2（MySQL 模式）：

| 数据域 | 表数量 | 核心数据表 |
| --- | :---: | --- |
| **立项与主体域** | 4 | `repair_report`、`project_info`、`counterparty`、`procurement_record` |
| **合同与资金账务域** | 4 | `contract_info`、`contract_change`、`payment_apply`、`fund_ledger` |
| **施工过程与结算域** | 4 | `site_entry_apply`、`site_permit_apply`、`completion_acceptance`、`project_settlement` |
| **多部门工作流引擎域** | 6 | `wf_definition`、`wf_node`、`wf_instance`、`wf_task`、`wf_coordination`、`wf_cc` |
| **留痕与基础设施域** | 4 | `approval_record`、`business_sequence`、`outbox_event`、`processed_event` |

> 数据库内建 9 条物理 `CHECK` 资金防负/守恒约束、生成列唯一索引（`active_invoice_no` 防一票多付、`running_biz_id` 防并发重复发起审批流）。详见 [docs/](docs/) 目录中的《数据库设计说明书》。

---

## 六、文档与实拍截图索引

| 类型 | 说明与路径 |
| --- | --- |
| **正式交付文档（Word）** | 存放于 [docs/](docs/) 目录，包含《数据库设计说明书》（37 页）与《系统操作与界面演示手册》（19 页，含 15 张实景截图） |
| **阶段设计文档** | [阶段一：数据库与对账](docs/stage1-database-design.md) · [阶段二：合同与变更](docs/stage2-contract-design.md) · [阶段三：付款与并发](docs/stage3-payment-concurrency.md) · [阶段四：Redis 与 MQ](docs/stage4-redis-mq.md) |
| **V2 规范与验收** | [V2 数据库设计](docs/database-design-v2.md) · [V2 接口契约](docs/v2-api-contract.md) · [防旁路审查](docs/v2-guard-review.md) · [验收指南](docs/acceptance-guide.md) |
| **实拍截图归档** | `docs/screenshots/01-login.png` ~ `15-flow-manage.png` |

---

## 七、快速启动指南

### 1. 后端启动（JDK 21 + Maven 3.9+）

```powershell
# 离线默认模式（H2 内存库，开箱即用，自动执行 Flyway V1~V7）
mvn -B test
mvn spring-boot:run
```

如需连接本机 MySQL 8.4 或 Docker Compose（MySQL + Redis + RabbitMQ）：

```powershell
# 方式 A：本机原生 + MySQL 8.4（密码通过环境变量注入，勿写入源码）
$env:DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:3306/contract_fund_guard?characterEncoding=UTF-8&connectionTimeZone=Asia/Shanghai'
$env:DATASOURCE_USERNAME = 'fundguard'
$env:DATASOURCE_PASSWORD = '<your-mysql-password>'
mvn -B -DskipTests package
java -jar target/contract-fund-guard-0.0.1-SNAPSHOT.jar --spring.profiles.active=native

# 方式 B：Docker Compose 完整基础设施
docker compose up -d --wait
java -jar target/contract-fund-guard-0.0.1-SNAPSHOT.jar --spring.profiles.active=mysql
```

- 健康检查：`http://localhost:8080/api/v1/health`
- Swagger API 文档：`http://localhost:8080/swagger-ui.html`

### 2. 前端启动（Node 20+ / pnpm）

```powershell
cd web
pnpm install
pnpm dev
```

默认访问地址：`http://localhost:9527`

### 3. 内置演示岗位账号（密码均为 `password123`）

| 账号 | 角色 | 校内岗位 |
| --- | --- | --- |
| `admin` | `ADMIN` | 基建与后勤处负责人 |
| `operator` | `OPERATOR` | 合同与项目经办人 |
| `audit` | `AUDIT` | 审计法务处审核员 |
| `finance` | `FINANCE` | 计划财务处审核员 |
| `leader` | `LEADER` | 分管校领导 |

> **安全提示**：正式环境部署前请替换内置演示账号，开启强制鉴权并配置至少 32 字节的随机 `FUNDGUARD_AUTH_SECRET`。
