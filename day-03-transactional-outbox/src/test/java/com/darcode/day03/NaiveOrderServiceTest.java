package com.darcode.day03;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.darcode.day03.messaging.EventPublisher;

import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ActiveProfiles("naive")
class NaiveOrderServiceTest extends AbstractOrderApiTest {

    @MockitoBean
    EventPublisher publisher;

    /**
     * Documents the bug: this test passes because it asserts that the event is lost for good.
     */
    @Test
    void brokerDown_orderIsSaved_butItsEventIsLostForever_documentsTheBug() {
        doThrow(brokerDown()).when(publisher).publish(any(), anyString(), anyString());

        HttpResponse<String> response = createOrder();

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(orders.count()).isEqualTo(1);
        // Nothing remembers that an event is owed: the publisher is never called a second time.
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> verify(publisher, times(1)).publish(any(), anyString(), anyString()));
        assertThat(outboxEvents.count()).isZero();
    }
}