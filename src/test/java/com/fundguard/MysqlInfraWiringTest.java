package com.fundguard;

import com.fundguard.cache.FundCachePort;
import com.fundguard.cache.RedisFundCache;
import com.fundguard.domain.entity.OutboxEvent;
import com.fundguard.lock.DistributedLockPort;
import com.fundguard.lock.RedisLuaDistributedLock;
import com.fundguard.outbox.OutboxPublisherPort;
import com.fundguard.outbox.RabbitOutboxPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

// 仅验证 mysql 配置装配、拓扑和发送协议。测试不连接外部 Redis、RabbitMQ 或 MySQL。
@ActiveProfiles("mysql")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wiring;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class MysqlInfraWiringTest {
    @Autowired FundCachePort cache;
    @Autowired DistributedLockPort locks;
    @Autowired OutboxPublisherPort publisher;
    @Autowired Declarables topology;
    @Autowired RabbitListenerEndpointRegistry listeners;

    @Test
    void mysqlEnablesRedisAndRabbitWithDurableDeadLetterTopology() {
        assertThat(cache).isInstanceOf(RedisFundCache.class);
        assertThat(locks).isInstanceOf(RedisLuaDistributedLock.class);
        assertThat(publisher).isInstanceOf(RabbitOutboxPublisher.class);
        assertThat(listeners.getListenerContainers()).hasSize(1);
        assertThat(topology.getDeclarablesByType(Exchange.class)).allMatch(Exchange::isDurable)
                .extracting(Exchange::getName, Exchange::getType)
                .containsExactlyInAnyOrder(tuple("fundguard.payment.exchange", "topic"),
                        tuple("fundguard.payment.dlx", "direct"));
        var queues = topology.getDeclarablesByType(Queue.class);
        assertThat(queues).allMatch(Queue::isDurable).extracting(Queue::getName)
                .containsExactlyInAnyOrder("fundguard.payment.queue", "fundguard.payment.dlq");
        assertThat(queues.stream().filter(q -> q.getName().equals("fundguard.payment.queue")).findFirst()
                .orElseThrow().getArguments()).containsEntry("x-dead-letter-exchange", "fundguard.payment.dlx")
                .containsEntry("x-dead-letter-routing-key", "payment.dead");
        assertThat(topology.getDeclarablesByType(Binding.class))
                .extracting(Binding::getExchange, Binding::getRoutingKey, Binding::getDestination)
                .containsExactlyInAnyOrder(tuple("fundguard.payment.exchange", "payment.#", "fundguard.payment.queue"),
                        tuple("fundguard.payment.dlx", "payment.dead", "fundguard.payment.dlq"));
    }

    @Test
    void publisherRequiresPositiveConfirmationAndNoReturn() throws Exception {
        var rabbit = mock(RabbitTemplate.class);
        var sender = new RabbitOutboxPublisher(rabbit);
        var event = new OutboxEvent();
        event.setEventType("PAYMENT_APPROVED");
        event.setEventId("event-1");
        event.setPayload("{\"applyNo\":\"A\"}");
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> {
            Message message = call.getArgument(2);
            var props = message.getMessageProperties();
            assertThat(props.getMessageId()).isEqualTo("event-1");
            assertThat(props.getType()).isEqualTo("PAYMENT_APPROVED");
            assertThat(props.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
            CorrelationData correlation = call.getArgument(3);
            int attempt = calls.incrementAndGet();
            if (attempt == 3) {
                correlation.setReturned(new ReturnedMessage(message, 312, "NO_ROUTE",
                        "fundguard.payment.exchange", "payment.approved"));
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(attempt != 2, "test"));
            return null;
        }).when(rabbit).send(eq("fundguard.payment.exchange"), eq("payment.approved"),
                any(Message.class), any(CorrelationData.class));
        sender.publish(event);
        assertThatThrownBy(() -> sender.publish(event)).hasMessageContaining("NACK");
        assertThatThrownBy(() -> sender.publish(event)).hasMessageContaining("NO_ROUTE");
    }
}
