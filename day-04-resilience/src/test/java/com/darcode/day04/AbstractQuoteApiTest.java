package com.darcode.day04;

import static org.assertj.core.api.Assertions.assertThat;

import com.darcode.day04.support.FakeCarrier;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Small numbers keep the tests fast: 10 server threads, 5 concurrent calls allowed, 500 ms timeouts.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.tomcat.threads.max=10",
        "carrier.connect-timeout=500ms",
        "carrier.read-timeout=500ms",
        "resilience.bulkhead-max-concurrent-calls=5",
        "resilience.breaker-open-duration=1s"
})
abstract class AbstractQuoteApiTest {

    protected static final String QUOTE_PATH = "/api/v1/shipping-quotes/P-1";
    protected static final String PING_PATH = "/api/v1/ping";
    protected static final long SLOW_MILLIS = 2_000;

    // Started once for the whole test run, never stopped: the forked test JVM exits at the end.
    protected static final FakeCarrier CARRIER = startCarrier();

    // HTTP/1.1 forced: a plain local server has no use for an HTTP/2 upgrade attempt.
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    protected record Result(int status, String body, long millis) {
    }

    protected record Storm(List<Result> quotes, Result ping) {
    }

    @Value("${local.server.port}")
    private int port;

    @DynamicPropertySource
    static void carrierUrl(DynamicPropertyRegistry registry) {
        registry.add("carrier.base-url", CARRIER::baseUrl);
    }

    @BeforeEach
    void resetCarrier() {
        CARRIER.setDelay(SLOW_MILLIS);
        CARRIER.reset();
    }

    @Test
    void ping_respondsOk() {
        assertThat(get(PING_PATH).status()).isEqualTo(200);
    }

    protected Result get(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        long start = System.nanoTime();
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return new Result(response.statusCode(), response.body(), (System.nanoTime() - start) / 1_000_000);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling the API", e);
        }
    }

    /**
     * Sends a burst of quote requests at the same moment, then one ping shortly after. The ping depends
     * on nobody: its latency tells how far the carrier's slowness has spread.
     */
    protected Storm runStorm(int quoteRequests, long pingAfterMillis) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(quoteRequests + 1);
        try {
            CountDownLatch startGate = new CountDownLatch(1);

            List<Future<Result>> quotes = new ArrayList<>();
            for (int i = 0; i < quoteRequests; i++) {
                quotes.add(pool.submit(() -> {
                    startGate.await();
                    return get(QUOTE_PATH);
                }));
            }
            Future<Result> ping = pool.submit(() -> {
                startGate.await();
                Thread.sleep(pingAfterMillis);
                return get(PING_PATH);
            });
            startGate.countDown();

            List<Result> quoteResults = new ArrayList<>();
            for (Future<Result> quote : quotes) {
                quoteResults.add(quote.get());
            }
            return new Storm(quoteResults, ping.get());
        } finally {
            pool.shutdownNow();
        }
    }

    protected static long count(List<Result> results, int status) {
        return results.stream().filter(result -> result.status() == status).count();
    }

    private static FakeCarrier startCarrier() {
        try {
            return FakeCarrier.start(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}