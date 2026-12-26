package com.darcode.day04;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("resilient")
class ResilientQuoteTest extends AbstractQuoteApiTest {

    @Test
    void slowCarrier_isContained_thenTheCircuitOpens_thenItRecovers() throws Exception {
        Storm storm = runStorm(15, 300);

        // Only 5 calls (the bulkhead size) ever reached the carrier, and they timed out.
        assertThat(count(storm.quotes(), 504)).isEqualTo(5);
        assertThat(count(storm.quotes(), 503)).isEqualTo(10);
        assertThat(storm.quotes()).filteredOn(result -> result.status() == 503)
                .allSatisfy(result -> assertThat(result.body()).contains("BULKHEAD_FULL"));
        assertThat(CARRIER.calls()).isEqualTo(5);
        // The endpoint that depends on nobody is untouched.
        assertThat(storm.ping().millis()).isLessThan(300);

        // Those 5 failures opened the circuit: calls are now refused without touching the carrier.
        Result refused = get(QUOTE_PATH);
        assertThat(refused.status()).isEqualTo(503);
        assertThat(refused.body()).contains("CIRCUIT_OPEN");
        assertThat(CARRIER.calls()).isEqualTo(5);

        // The carrier heals. After the open duration, probe calls get through and close the circuit.
        CARRIER.setDelay(0);
        await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(200))
                .until(() -> get(QUOTE_PATH).status() == 200);
    }
}