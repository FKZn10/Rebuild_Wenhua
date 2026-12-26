package com.fundguard.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "fundguard.mq", name = "enabled", havingValue = "true")
public class RabbitMqConfig {
    static final String EXCHANGE = "fundguard.payment.exchange";
    static final String QUEUE = "fundguard.payment.queue";
    private static final String DEAD_KEY = "payment.dead";
    private final PaymentEventConsumer consumer;

    @Bean
    public Declarables paymentTopology() {
        var exchange = new TopicExchange(EXCHANGE, true, false);
        var dlx = new DirectExchange("fundguard.payment.dlx", true, false);
        var queue = QueueBuilder.durable(QUEUE).deadLetterExchange(dlx.getName())
                .deadLetterRoutingKey(DEAD_KEY).build();
        var dlq = QueueBuilder.durable("fundguard.payment.dlq").build();
        return new Declarables(exchange, dlx, queue, dlq,
                BindingBuilder.bind(queue).to(exchange).with("payment.#"),
                BindingBuilder.bind(dlq).to(dlx).with(DEAD_KEY));
    }

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        var properties = message.getMessageProperties();
        consumer.handleEvent(properties.getMessageId(), properties.getType(),
                new String(message.getBody(), StandardCharsets.UTF_8));
    }
}
