package com.fundguard.outbox;

import com.fundguard.domain.entity.OutboxEvent;

public interface OutboxPublisherPort {
    void publish(OutboxEvent event) throws Exception;
}
