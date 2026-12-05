package com.darcode.day03;

import static org.assertj.core.api.Assertions.assertThat;

import com.darcode.day03.repository.CustomerOrderRepository;
import com.darcode.day03.repository.OutboxEventRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

// A short poll interval keeps the relay tests fast.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "outbox.poll-interval-ms=100")
@Import(TestcontainersConfiguration.class)
abstract class AbstractOrderApiTest {

    private static final String VALID_ORDER = "{\"customerId\":42,\"amountCents\":2500}";

    // HTTP/1.1 forced: a plain local server has no use for an HTTP/2 upgrade attempt.
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    @Value("${local.server.port}")
    private int port;

    @Autowired
    protected CustomerOrderRepository orders;

    @Autowired
    protected OutboxEventRepository outboxEvents;

    @BeforeEach
    void cleanDatabase() {
        outboxEvents.deleteAllInBatch();
        orders.deleteAllInBatch();
    }

    @Test
    void invalidRequest_isRejected() {
        HttpResponse<String> response = post("{\"customerId\":42,\"amountCents\":0}");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(orders.count()).isZero();
    }

    protected HttpResponse<String> createOrder() {
        return post(VALID_ORDER);
    }

    protected static AmqpConnectException brokerDown() {
        return new AmqpConnectException(new IOException("broker is down"));
    }

    private HttpResponse<String> post(String body) {
        HttpRequest request = HttpRequest
                .newBuilder(URI.create("http://localhost:" + port + "/api/v1/orders"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling the API", e);
        }
    }
}