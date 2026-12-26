package com.fundguard.outbox;

import com.fundguard.domain.enums.OutboxStatus;
import com.fundguard.domain.vo.OutboxDispatchResultVO;
import com.fundguard.mapper.OutboxEventMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static com.fundguard.domain.enums.OutboxStatus.*;

@Slf4j
@Service
public class OutboxRelayService {
    private final OutboxEventMapper events;
    private final OutboxPublisherPort publisher;
    private final TransactionTemplate tx;
    private final int maxRetries;

    public OutboxRelayService(OutboxEventMapper events, OutboxPublisherPort publisher,
                              PlatformTransactionManager manager,
                              @Value("${fundguard.outbox.max-retries:3}") int maxRetries) {
        this.events = events;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(manager);
        this.maxRetries = maxRetries;
    }

    public OutboxDispatchResultVO dispatchDueEvents() {
        int sent = 0, retried = 0, dead = 0;
        for (long id : events.dueIds()) {
            // 逐条提交，跳过其他实例已锁定或已处理的事件。
            var outcome = tx.execute(status -> dispatchOne(id));
            if (outcome == SENT) sent++;
            if (outcome == RETRY) retried++;
            if (outcome == DEAD) dead++;
            if (Thread.currentThread().isInterrupted()) break;
        }
        return new OutboxDispatchResultVO(sent + retried + dead, sent, retried, dead);
    }

    private OutboxStatus dispatchOne(long id) {
        var event = events.lockDue(id);
        if (event == null) return null;
        try {
            publisher.publish(event);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            int attempt = event.getRetryCount() + 1;
            var status = attempt >= maxRetries ? DEAD : RETRY;
            String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            events.markFailed(id, status, error.substring(0, Math.min(error.length(), 500)),
                    10L << Math.min(attempt - 1, 12));
            log.warn("付款事件投递失败 eventId={} attempt={} status={}", event.getEventId(), attempt, status);
            return status;
        }
        events.markSent(id);
        return SENT;
    }
}
