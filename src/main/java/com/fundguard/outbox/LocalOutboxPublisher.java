package com.fundguard.outbox;

import com.fundguard.domain.entity.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.mq", name = "enabled", havingValue = "false", matchIfMissing = true)
public class LocalOutboxPublisher implements OutboxPublisherPort {
    private final PaymentEventConsumer consumer;

    @Override
    public void publish(OutboxEvent event) {
        consumer.handleEvent(event.getEventId(), event.getEventType(), event.getPayload());
    }
}
