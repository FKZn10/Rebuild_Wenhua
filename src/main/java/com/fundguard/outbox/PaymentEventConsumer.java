package com.fundguard.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventConsumer {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    // 本地同步投递使用保存点，消费失败时外层仍可记录 RETRY；MQ 独立调用时开启事务。
    @Transactional(propagation = Propagation.NESTED)
    public void handleEvent(String eventId, String eventType, String payload) {
        Assert.hasText(eventId, "缺少付款事件 ID");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id=?", Long.class, eventId) > 0) {
            log.info("跳过已消费付款事件 {}", eventId);
            return;
        }
        Assert.hasText(eventType, "缺少付款事件类型");
        boolean audit = "AUDIT_PUSH".equals(eventType);
        try {
            var body = json.readTree(payload);
            if (audit) {
                Assert.hasText(body.path("bizNo").asText(body.path("settlementNo").asText(null)), "审计事件缺少单据编号");
            } else {
                Assert.hasText(body.path("applyNo").asText(null), "付款事件缺少申请编号");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("付款事件 JSON 无效", e);
        }
        try {
            jdbc.update("""
                    INSERT INTO processed_event(event_id, event_type, consumer_name)
                    VALUES (?, ?, ?)
                    """, eventId, eventType, audit ? "audit-push-simulator" : "payment-event-consumer");
        } catch (DuplicateKeyException concurrentDelivery) {
            log.info("跳过并发重复付款事件 {}", eventId);
            return;
        }
        if (audit) recordSimulatedDelivery(eventId);
        log.info("已记录事件消费 eventId={} type={}", eventId, eventType);
    }

    // 从本地事务发件箱确定单据归属。模拟接收只更新投递状态，绝不触碰审批结论或金额。
    private void recordSimulatedDelivery(String eventId) {
        var event = jdbc.queryForMap("""
                SELECT aggregate_type, aggregate_id, payload FROM outbox_event
                WHERE event_id = ? AND event_type = 'AUDIT_PUSH'
                """, eventId);
        String type = (String) event.get("aggregate_type");
        long id = Long.parseLong(event.get("aggregate_id").toString());
        if (!"PROJECT_SETTLEMENT".equals(type)) {
            try {
                long instanceId = json.readTree(event.get("payload").toString()).path("instanceId").asLong();
                jdbc.update("""
                        UPDATE wf_instance SET audit_push_status = 'SENT', version = version + 1
                        WHERE id = ? AND biz_type = ? AND biz_id = ? AND status = 'APPROVED'
                        """, instanceId, type, id);
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("审计推送内容无效", e);
            }
        }
        switch (type) {
            case "CONTRACT_SIGN" -> jdbc.update(
                    "UPDATE contract_info SET audit_push_status='SENT', version=version+1 WHERE id=?", id);
            case "PAYMENT_APPLY" -> jdbc.update(
                    "UPDATE payment_apply SET audit_push_status='SENT', version=version+1 WHERE id=?", id);
            case "SETTLEMENT_APPROVAL", "PROJECT_SETTLEMENT" -> jdbc.update(
                    "UPDATE project_settlement SET audit_push_status='SENT' WHERE id=?", id);
        }
    }
}
