package com.darcode.day04;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("timeout")
class TimeoutQuoteTest extends AbstractQuoteApiTest {

    @Test
    void slowCarrier_isCutOffAfterTheTimeout_butEveryRequestStillReachesIt() throws Exception {
        Storm storm = runStorm(15, 300);

        assertThat(storm.quotes()).allSatisfy(result -> {
            assertThat(result.status()).isEqualTo(504);
            assertThat(result.body()).contains("CARRIER_TIMEOUT");
        });
        // Threads are released after 500 ms instead of 2 s, so the ping waits far less.
        assertThat(storm.ping().millis()).isLessThan(1_000);
        // But every single request still burnt a thread and hit the struggling carrier.
        assertThat(CARRIER.calls()).isEqualTo(15);
    }
}