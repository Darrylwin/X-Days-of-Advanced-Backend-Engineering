package com.darcode.day03;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.darcode.day03.domain.OutboxEvent;
import com.darcode.day03.messaging.EventPublisher;
import com.darcode.day03.messaging.OrderCreatedEvent;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("outbox")
class OutboxOrderServiceTest extends AbstractOrderApiTest {

    @MockitoBean
    EventPublisher publisher;

    @Test
    void createdOrder_hasItsEventPublished_withTheStoredEventId() {
        HttpResponse<String> response = createOrder();

        assertThat(response.statusCode()).isEqualTo(201);
        await().atMost(Duration.ofSeconds(5)).until(() -> outboxEvents.countByPublishedAtIsNull() == 0);

        OutboxEvent event = outboxEvents.findAll().get(0);
        verify(publisher).publish(eq(event.getEventId()), eq(OrderCreatedEvent.TYPE), eq(event.getPayload()));
    }

    @Test
    void brokerDown_orderIsSaved_eventWaitsInTheOutbox_andIsPublishedOnRecovery() {
        doThrow(brokerDown()).when(publisher).publish(any(), anyString(), anyString());

        HttpResponse<String> response = createOrder();

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(orders.count()).isEqualTo(1);
        // The relay keeps trying and keeps failing: the event stays pending, it is not lost.
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(outboxEvents.countByPublishedAtIsNull()).isEqualTo(1));

        UUID eventId = outboxEvents.findAll().get(0).getEventId();

        // The broker is back: publish() succeeds again.
        reset(publisher);
        await().atMost(Duration.ofSeconds(5)).until(() -> outboxEvents.countByPublishedAtIsNull() == 0);

        verify(publisher, times(1)).publish(eq(eventId), eq(OrderCreatedEvent.TYPE), anyString());
    }
}