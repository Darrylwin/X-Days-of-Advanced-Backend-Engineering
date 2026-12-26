package com.darcode.day04;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("naive")
class NaiveQuoteTest extends AbstractQuoteApiTest {

    /**
     * Documents the bug: this test passes because it asserts that an unrelated endpoint gets stuck.
     */
    @Test
    void slowCarrier_freezesAnEndpointThatDoesNotEvenCallIt_documentsTheBug() throws Exception {
        // 10 server threads: 10 quotes are blocked, 5 wait for a thread, and the ping waits behind them.
        Storm storm = runStorm(15, 300);

        assertThat(storm.quotes()).allSatisfy(result -> assertThat(result.status()).isEqualTo(200));
        assertThat(storm.ping().status()).isEqualTo(200);
        assertThat(storm.ping().millis()).isGreaterThan(1_000);
    }
}