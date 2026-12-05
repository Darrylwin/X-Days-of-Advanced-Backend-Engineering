package com.darcode.day03;

import static org.assertj.core.api.Assertions.assertThat;

import com.darcode.day03.messaging.EventPublisher;
import com.darcode.day03.messaging.OrderCreatedEvent;
import com.darcode.day03.messaging.Topology;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

// The relay is effectively switched off: this test talks to a real broker through the publisher only.
@ActiveProfiles("outbox")
@SpringBootTest(properties = "outbox.poll-interval-ms=3600000")
@Import(TestcontainersConfiguration.class)
class EventPublisherBrokerTest {

    @Autowired
    EventPublisher publisher;

    @Autowired
    RabbitTemplate rabbitTemplate;

    @Test
    void publishedEvent_reachesTheQueue_withItsEventIdAsMessageId() {
        UUID eventId = UUID.randomUUID();
        String payload = "{\"orderId\":1,\"customerId\":42,\"amountCents\":2500}";

        publisher.publish(eventId, OrderCreatedEvent.TYPE, payload);

        Message received = rabbitTemplate.receive(Topology.ORDER_EVENTS_QUEUE, 5_000);
        assertThat(received).isNotNull();
        assertThat(received.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo(payload);
    }
}