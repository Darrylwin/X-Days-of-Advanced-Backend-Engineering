package com.darcode.day03.messaging;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class EventPublisher {

    private static final long CONFIRM_TIMEOUT_MS = 5_000;

    private final RabbitTemplate rabbitTemplate;

    EventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * Publishes one event and waits until the broker confirms it has taken responsibility for it.
     * "Sent on the connection" is not enough: only a confirmation means the message will not be lost.
     *
     * @throws AmqpException if the broker is unreachable or does not confirm in time
     */
    public void publish(UUID eventId, String type, String payload) {
        Message message = MessageBuilder.withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(eventId.toString())
                .setType(type)
                .build();

        rabbitTemplate.invoke(operations -> {
            operations.send(Topology.ORDERS_EXCHANGE, type, message);
            operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MS);
            return null;
        });
    }
}