# 阶段四 · 缓存、付款防重与可靠投递

## 1. 用 H2 跑通一次投递

在后端根目录用 JDK 21 和 Maven 3.9.x 执行以下 PowerShell 命令。默认的 `local` 配置关闭 Redis 与 RabbitMQ 自动装配，使用进程内缓存、锁和同步投递。这里临时关闭自动扫描，方便观察初始状态。

```powershell
mvn -B clean test
mvn spring-boot:run "-Dspring-boot.run.arguments=--fundguard.outbox.poll-enabled=false"
```

打开第二个 PowerShell 窗口，使用默认的本地演示身份执行以下命令。若开启强制登录，手动投递需带管理员的 Bearer 令牌。

```powershell
$api = 'http://localhost:8080/api/v1'
(Invoke-RestMethod "$api/outbox/status").data
$body = '{"contractId":1,"payStage":"PROGRESS","applyAmount":10,"idempotencyKey":"stage4-demo"}'
Invoke-RestMethod "$api/payments" -Method Post -ContentType 'application/json' -Body $body
(Invoke-RestMethod "$api/outbox?status=NEW&page=1&size=50").data.rows
(Invoke-RestMethod "$api/outbox/dispatch" -Method Post).data
(Invoke-RestMethod "$api/outbox/status").data
(Invoke-RestMethod "$api/outbox/dispatch" -Method Post).data
```

全新 H2 库初始只有种子事件 `evt-payment-2026-004`。新付款再生成一条。第一次手动扫描应返回 `scanned=2, sent=2, retried=0, dead=0`，第二次扫描应全部为 0。用 README 中的 H2 Console 连接信息核对消费审计。

```sql
SELECT o.event_id, o.status, o.retry_count, o.sent_at, p.consumer_name, p.processed_at
FROM outbox_event o LEFT JOIN processed_event p ON p.event_id = o.event_id
ORDER BY o.created_at DESC, o.id DESC;
```

正常启动用 `mvn spring-boot:run`。默认启用自动扫描，首次扫描可能在首个 HTTP 请求之前就处理完种子事件。测试在测试资源中禁用轮询。

## 2. 切换 Docker Compose

先停止本地应用，确认 Docker 引擎运行，在后端根目录执行以下命令。

```powershell
docker compose up -d --wait
docker compose ps
mvn spring-boot:run "-Dspring-boot.run.profiles=mysql"
```

| 组件 | 本机默认端口 | 与 Compose 共用的环境变量 |
| --- | --- | --- |
| MySQL 8 | 3306 | `MYSQL_PORT`、`MYSQL_DATABASE`、`MYSQL_USER`、`MYSQL_PASSWORD` |
| Redis 7 | 6379 | `REDIS_PASSWORD` |
| RabbitMQ 3 | AMQP 5672，管理台 15672 | `RABBITMQ_USER`、`RABBITMQ_PASSWORD` |

默认值与 [Compose](../docker-compose.yml) 一致，仅供本地演示。请在同一 PowerShell 窗口先设置环境变量再启动 Compose 和 Maven。应用还支持 `MYSQL_HOST`、`REDIS_HOST`、`REDIS_PORT`、`RABBITMQ_HOST` 和 `RABBITMQ_PORT`。更改应用端口配置时需同步调整端口映射。停止应用后执行 `docker compose down`，数据卷会保留。

检查 `GET /api/v1/health` 的数据库类型和 `GET /api/v1/outbox/status` 的模式。两种模式值来自配置，连通性需要另外验证。提交付款后可在 [管理台](http://localhost:15672/) 查看入队、确认和死信数量，再用上面的 SQL 核对消费记录。

## 3. 项目资金 Cache-Aside

`GET /api/v1/projects` 只缓存无筛选首页，按每页 20 条和 100 条分开。缓存未命中时回源数据库，写入 60～75 秒的随机 TTL。带筛选条件、其他分页和已有写事务中的查询直接查数据库。

新建项目、合同签约生效、变更审批生效、冻结、驳回、撤回和拨付都会注册 `afterCommit` 回调。事务回滚时不失效。提交后本地替换缓存表，Redis 增加版本号，旧版本按 TTL 回收。并发慢查询只能回填读库前获取的版本。Redis 读写失败时汇总可回源，失效失败时旧值可能暂存到过期。支付限额始终按数据库行锁内的金额校验。

## 4. 付款入口的三层保护

1. 对去除首尾空白的幂等键执行 `SET lock:payment:idem:{idempotencyKey} token NX PX 10000`。同键请求在事务外最多等待约 2 秒，超时返回 HTTP 409 和业务码 `40901`。本地使用原子插入、过期替换和条件删除。
2. 合同记录加行锁后再次查询幂等键，检查余额和支付上限。同键且合同、阶段和金额一致时返回原付款单。
3. 数据库唯一约束兜底。租约超时或并发重放都不能生成两笔同键付款。

事务结束后通过 Lua 在 Redis 内一次完成比较和删除。旧持有者超时后，即使新请求已经取得相同键，也无法误删新锁。

```lua
if redis.call('get', KEYS[1]) == ARGV[1] then
    return redis.call('del', KEYS[1])
else
    return 0
end
```

## 5. 投递、死信与消费去重

付款单、资金流水、审批记录和 `outbox_event` 在同一个事务内写入。提交、批准、驳回、拨付分别对应 `payment.submitted`、`payment.approved`、`payment.rejected`、`payment.paid`。沿用阶段三规则，撤回只释放冻结并记账。

- **扫描**。定时与手动调用共用同一服务。默认每轮结束后等待 5000 毫秒，从 `NEW` 和到期的 `RETRY` 中选取最多 20 条，逐条用 `FOR UPDATE SKIP LOCKED` 复核状态。可通过 `fundguard.outbox.poll-enabled`、`poll-interval-ms` 和 `max-retries` 调整同一配置段。
- **发布**。本地直接调用消费者。RabbitMQ 使用持久化消息、`messageId=eventId`、`type=eventType`，发送到持久化 Topic 交换机 `fundguard.payment.exchange`。主队列 `fundguard.payment.queue` 绑定 `payment.#`。收到正向确认且未被退回才标记 `SENT`，同时清空错误和下次重试时间。
- **发布失败**。记录错误摘要并递增失败次数。默认前两次分别等待约 10 秒和 20 秒，第三次标为 `DEAD` 并停止扫描。超时后可能重复投递，消费方必须幂等。
- **消费**。收到消息后先查 `processed_event`，再用唯一键 `uk_processed_event_id` 处理并发重复。消费结果记录事件、消费者和时间。当前消费只做审计，资金变动由原付款事务完成。真实 MQ 下 `SENT` 表示代理确认，消费完成以审计记录为准。
- **消费失败**。监听器拒绝异常消息并关闭自动重新入队，主队列将其转交 Direct 死信交换机 `fundguard.payment.dlx`，再按 `payment.dead` 路由到 `fundguard.payment.dlq`。Outbox 的 `DEAD` 统计只覆盖发布失败，消费死信请在 RabbitMQ 查看。

## 6. 接口速查

| 接口 | data 内容 |
| --- | --- |
| `GET /api/v1/outbox?page=1&size=50&status=NEW` | `rows` 和 `total`，按创建时间、主键降序。省略 status 查全部 |
| `GET /api/v1/outbox/status` | `redisEnabled`、`redisMode`、`mqEnabled`、`mqMode`，以及待投递、已发送、终止三项计数。待投递包含尚未到期的 RETRY |
| `POST /api/v1/outbox/dispatch` | 本轮实际处理的 `scanned`、`sent`、`retried`、`dead`，不跳过退避限制 |
