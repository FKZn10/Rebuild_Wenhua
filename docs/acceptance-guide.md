# 文华学院 · 设施升级管理系统（V2 全闭环）验收指南

> 项目根目录：`D:\Desktop\咸宁\contract-fund-guard`（`D:\Desktop\咸宁\PM-Lab` 全程只读、零修改）

## 一、本机快速启动

### 1. 启动后端（推荐 `local` 离线开箱模式，或 `native` 连本机 WSL Redis 7）

```powershell
Set-Location 'D:\Desktop\咸宁\contract-fund-guard'
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
& 'C:\Users\Administrator\.m2\wrapper\dists\apache-maven-3.9.16\56ba1f9f\bin\mvn.cmd' spring-boot:run '-Dspring-boot.run.profiles=local'
```

- 如需连本机 WSL Redis 7（`127.0.0.1:6379`）：把 `local` 改为 `native`；如需连本机 `MySQL84D`（`3306`），提前设置 `DATASOURCE_URL / DATASOURCE_USERNAME / DATASOURCE_PASSWORD`。
- Swagger 文档：`http://localhost:8080/swagger-ui.html`
- 健康检查：`http://localhost:8080/api/v1/health`

### 2. 启动前端（端口 `9527`）

```powershell
Set-Location 'D:\Desktop\咸宁\contract-fund-guard\web'
pnpm dev
```

浏览器打开：`http://localhost:9527`（Vite 已配置 `/api` 代理至 `http://127.0.0.1:8080`）。

---

## 二、内置 5 个文华学院角色账号（密码均为 `password123`）

- **`admin`** — `ADMIN` — 周明（基建与后勤处）：全权限，负责立项分流、合同/变更/付款/验收/结算业务会签、入校身份证脱敏明文核验。
- **`operator`** — `OPERATOR` — 林青（基建科经办）：发起修缮申报、采购登记、合同起草与会签、变更签证、施工入校/许可/验收、付款与结算送审。
- **`audit`** — `AUDIT` — 陈默（审计法务处）：合同法务会签、变更投控测算、付款投控核价与**部分核减**、竣工联合验收、结算初审与推送审计。
- **`finance`** — `FINANCE` — 唐静（计划财务处）：合同与付款财务并行复核、经费来源核定、结算复核、**财务确认拨付（`settle`）**。
- **`leader`** — `LEADER` — 王振华（分管校领导）：金额 `≥ 50 万元` 的合同签约、变更签证、资金支付与工程结算终审审批。

进入系统后，右上角头像下拉菜单可直接一键切换这 5 个岗位并自动换取真实 JWT Token，方便单机验收多人并行会签。

---

## 三、全业务闭环验收路线（6 大菜单一键串联）

### 1. 首页工作台（`/home`）
- 检查文华学院红枫校训石登录页、深红主视觉顶栏及工作台三列布局。
- 「我的待办」实时拉取 `/api/v1/workflows/todos`，默认展示预置在途会签 `LC-2026-001`（博学楼二期进度款 `200.00 万`）。

### 2. 项目管理：修缮申报 → 立项 → 采购 → 看板（`/project-manage/*`）
- **修缮申报**（`/project-manage/repair`）：新增报修后点「分流转正式立项」，自动创建项目并回填立项编号。
- **采购登记**（`/project-manage/procurement`）：尝试登记超出项目总预算的成交额会被 `40905` 拦截；登记预算内中标结果后进入合同签约。
- **项目看板**（`/project-manage/board`）：一屏聚合该项目的报修、采购、参建单位、合同、变更、付款、施工入校/验收与工程结算。

### 3. 合同管理：多部门并行会签 + 变更分级 + 漏洞防线（`/contract/*`）
- **合同台账**（`/contract/list`）：关联采购成交单新建草稿，点「发起会签」启动 `ADMIN + AUDIT + FINANCE` 三方并行全签（`≥50 万` 自动流转 `LEADER`）；全员签完后合同自动生效并扣占项目预算。
- **漏洞 1 验证**：再建超项目剩余预算的合同或增补变更 → 后端返回 `40905` 拦截。
- **变更签证**（`/contract/change`）：自动按 `<10 万 / 10~50 万 / ≥50 万` 分级会签；**漏洞 2 验证**：尝试大额核减击穿 `现价 × 最高支付比例` 上限 → 立即返回 `40905` 拦截。

### 4. 待办中心 & 流程管理（`/todo-center`、`/flow-manage`）
- **临时沟通（协办征询）**：任意待办点击「发起沟通」向其他处室征询 → 主待办自动挂起为「沟通中」（不可强行通过），对方在「待反馈」页签提交反馈后自动解挂恢复。
- **退回 / 抄送 / 会签单打印**：支持退回上一节点或发起人、查阅「抄送我的」、一键打开打印版《文华学院工程事项多部门会签单》。

### 5. 施工过程管理（`/construction`）
- **施工入校报备**：人员列表默认身份证脱敏（`420111********1234`），仅 `ADMIN` 角色支持明文核验。
- **开工 / 动火 / 临水临电许可**：支持提交安全作业许可并走审批流。
- **竣工联合验收**：三方并行联合验收会签通过后，自动解锁工程结算送审资格。

### 6. 资金与结算：部分核减 + 结算审定 + 质保金 + 0 误差对账（`/pay/*`）
- **工程结算与审计**（`/pay/settlement`）：未完成竣工验收禁止送审（`40904`）；验收通过后可发起结算送审、推送审计（写入 Outbox 审计记录）并审定造价与质保金比例。
- **合同付款**（`/pay/contract-pay`）：
  - **漏洞 3 验证**：未结算审定前直接申领 `结算款` 或 `质保金` → 返回 `40904` 拦截。
  - **投控部分核减**：`audit` 角色在待办或付款页调低「核定金额」→ 立即释放差额冻结额度并补写 `PAY_UNFREEZE` 流水。
  - 全部会签通过后，切 `finance` 角色完成「财务确认拨付」。
- **经费与资金台账**（`/pay/budget-ledger`）：查看经费下钻明细，点击「全库实时对账」验证 `0 误差`。

---

## 四、一键复跑全部 77 个后端自动化测试 & 重置文华学院全套演示数据

- 默认已开启强制 JWT 登录（`fundguard.auth.enforce=true`）与服务端强制会签（`fundguard.workflow.enforce=true`），详细独立审核报告见 [v2-guard-review.md](./v2-guard-review.md)。
- 一键重置本机 MySQL 8.4 为文华学院 12+ 项目全场景演示数据（通过真实 API 写入并自动 0 误差对账）：
  ```powershell
  $env:SPRING_DATASOURCE_PASSWORD = '<你的MySQL密码>'
  & 'D:\Desktop\咸宁\contract-fund-guard\scripts\seed-wenhua-showcase.ps1'
  ```

```powershell
Set-Location 'D:\Desktop\咸宁\contract-fund-guard'
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
& 'C:\Users\Administrator\.m2\wrapper\dists\apache-maven-3.9.16\56ba1f9f\bin\mvn.cmd' -B clean test
```
