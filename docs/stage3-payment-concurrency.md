# 阶段三 · 合同付款与并发防超付

## 1. 用三个账号走一遍付款

启动本地服务，打开 [Swagger UI](http://localhost:8080/swagger-ui.html)。下文路径都以 `/api/v1` 开头。

1. 调用 `POST /auth/login`，提交 `{"username":"operator","password":"password123"}`。把 `data.token` 填入 Swagger 的 **Authorize**，再用 `GET /auth/me` 核对身份。其他客户端发送 `Authorization: Bearer <token>`。
2. 用经办账号调用 `POST /payments`，在种子合同 1 上申请一笔进度款。记下返回的付款单 `data.id`。
3. 换管理员账号 `admin`，调用 `POST /payments/{id}/approve`。换财务账号 `finance`，调用 `POST /payments/{id}/settle`。密码均为 `password123`。两个动作可以不传请求体，系统会自动生成凭证号。
4. 查 `GET /payments/{id}` 查看单据和审批轨迹，再查 `GET /ledgers/reconcile` 核对账目。

第 2 步的示例请求体如下。

```json
{
  "contractId": 1, "payStage": "PROGRESS", "applyAmount": 100000.00,
  "invoiceNo": "FP-DEMO-001", "idempotencyKey": "demo-progress-001", "remark": "本期进度款"
}
```

经办和管理员可发起合同、变更、付款或撤回付款。仅管理员可审批或驳回变更、付款。财务和管理员可拨付。已登录时按签名验证后的身份留痕。无权限返回 `40301`。

**仅供本地教学。** 默认 `fundguard.auth.enforce=false`，省略鉴权头可按管理员调试，`/auth/me` 始终需要有效凭证。携带无效或过期凭证返回 `40101`。设置 `FUNDGUARD_AUTH_ENFORCE=true` 后，业务接口全部要求登录。HS256 凭证有效期两小时，未配置 `FUNDGUARD_AUTH_SECRET` 时重启会更换密钥。自设密钥至少 32 字节。演示账号和共享密码不适合生产环境。

## 2. 提交先冻结，拨付再转实付

以合同现额 100 万元、支付上限 80% 为例，最高可支付 80 万元。每次申请都检查 **累计实付 + 当前冻结 + 本次申请 ≤ 最高可支付额**，同时不能超过合同现额。金额由 `BigDecimal` 计算，比例上限四舍五入到分。合同账面可用额为现额减实付和冻结，达到比例上限后账面仍可能有余额。

提交即从 `DRAFT` 进入 `PENDING`，写 `PAY_FREEZE`，先占用申请额度。`PaymentStateMachine` 用两层 `EnumMap` 按当前状态、操作查找下一状态。查不到就返回 `40904`。

| 当前状态 | 操作 | 下一状态 | 资金变化 |
|---|---|---|---|
| PENDING | APPROVE | APPROVED | 保持冻结，审批流水金额为 0 |
| PENDING | REJECT | REJECTED | 释放冻结，恢复可用额 |
| PENDING | WITHDRAW | WITHDRAWN | 释放冻结，恢复可用额 |
| APPROVED | PAY | PAID | 合同冻结转实付，项目实付同步增加，可用额不变 |

单据、合同、项目、资金流水、审批轨迹和本地发件箱在同一事务提交。提交、通过、驳回、实付写入 `NEW` 事件，撤回仅记资金流水和轨迹。当前阶段不投递消息。测试会故意让发件箱写入失败，确认拨付回滚后可以安全重试。

## 3. 为什么并发申请不会重复入账

- **幂等键**识别同一次提交。网络重试沿用原键，合同、阶段、金额相同则返回原单，金额用 `compareTo` 比较。换参数复用原键返回 `40901`。等待合同行锁后再次查库，避免两个并发重试都冻结。
- **发票号**去掉首尾空格后按全库去重。待审、已通过、已付款都会占用发票。驳回、撤回后换新幂等键可复用。V3 为有效发票生成列加唯一索引，跨合同同时提交也只能有一笔成功。
- **悲观锁**用 `SELECT ... FOR UPDATE` 锁住当前合同，拿到锁后按最新余额计算上限。审批和拨付先锁付款单，再锁合同，拨付还会锁项目。**乐观锁**由 MyBatis-Plus 的 `@Version` 在更新时核对版本，影响行数不为 1 则回滚。
- **并发发号**由 V3 的 `business_sequence` 按 `FK`、`LS`、`PZ` 分行管理。首次使用时接续已有编号，持锁到事务结束。即便两笔付款锁的是不同合同，也不能同时取走同一个流水号。代价是同类型发号需要短暂排队。

## 4. 复现 20 线程测试

在后端根目录运行 `mvn -B "-Dtest=PaymentConcurrencyAndStateMachineTest" test`，全量回归用 `mvn -B clean test`。

测试在独立 H2 内存库新建并激活 100 万元合同，用 `CyclicBarrier` 让 20 个线程就绪后同时通过 MockMvc 请求，每笔 10 万元，幂等键各不相同。每个请求独立提交，连接池上限为 24。第 8 笔成功后，冻结已达 80 万元，后续 12 笔都应返回 `40905`。再检查 8 个不同申请号、8 个不同冻结流水号、冻结额 `800000.00`，以及对账结果 `consistent=true`、`issues=[]`。这是本地并发正确性测试，尚未测量真实 MySQL 或网络环境的吞吐量。
