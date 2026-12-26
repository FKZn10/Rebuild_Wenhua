package com.fundguard.outbox;

import com.fundguard.domain.entity.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.mq", name = "enabled", havingValue = "true")
public class RabbitOutboxPublisher implements OutboxPublisherPort {
    private final RabbitTemplate rabbit;

    @Override
    public void publish(OutboxEvent event) throws Exception {
        String route = switch (event.getEventType()) {
            case "AUDIT_PUSH" -> "payment.audit.push";
            case "PAYMENT_SUBMITTED" -> "payment.submitted";
            case "PAYMENT_APPROVED" -> "payment.approved";
            case "PAYMENT_REJECTED" -> "payment.rejected";
            case "PAYMENT_PAID" -> "payment.paid";
            default -> throw new IllegalArgumentException("未知付款事件类型");
        };
        var message = MessageBuilder.withBody(event.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.getEventId()).setType(event.getEventType())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
        // 每次重试使用独立的确认 ID，业务 messageId 保持不变。
        var correlation = new CorrelationData();
        rabbit.send(RabbitMqConfig.EXCHANGE, route, message, correlation);
        var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirm.isAck()) throw new IllegalStateException("RabbitMQ NACK: " + confirm.getReason());
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("RabbitMQ 退回消息: " + correlation.getReturned().getReplyText());
        }
    }
}
