package com.fundguard.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.outbox", name = "poll-enabled", havingValue = "true")
public class OutboxPoller {
    private final OutboxRelayService relay;

    @Scheduled(fixedDelayString = "${fundguard.outbox.poll-interval-ms:5000}")
    public void poll() {
        relay.dispatchDueEvents();
    }
}
