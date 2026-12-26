package com.darcode.day04.config;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("resilient")
class ResilienceConfig {

    private static final Logger log = LoggerFactory.getLogger(ResilienceConfig.class);

    @Bean
    CircuitBreaker carrierCircuitBreaker(ResilienceProperties properties) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                // Judge the last N calls, but only once at least M of them have been recorded.
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(properties.breakerWindowSize())
                .minimumNumberOfCalls(properties.breakerMinimumCalls())
                // OPEN when this percentage of the recorded calls failed.
                .failureRateThreshold(properties.breakerFailureRateThreshold())
                // How long to refuse every call before letting a few probes through.
                .waitDurationInOpenState(properties.breakerOpenDuration())
                // HALF_OPEN: how many probe calls decide between CLOSED and OPEN again.
                .permittedNumberOfCallsInHalfOpenState(properties.breakerHalfOpenCalls())
                .build();

        CircuitBreaker breaker = CircuitBreaker.of("carrier", config);
        // The demo script reads these lines to show the full cycle: CLOSED, OPEN, HALF_OPEN, CLOSED.
        breaker.getEventPublisher().onStateTransition(event ->
                log.info("Circuit breaker '{}' state transition: {}",
                        event.getCircuitBreakerName(), event.getStateTransition()));
        return breaker;
    }

    @Bean
    Bulkhead carrierBulkhead(ResilienceProperties properties) {
        BulkheadConfig config = BulkheadConfig.custom()
                .maxConcurrentCalls(properties.bulkheadMaxConcurrentCalls())
                // Do not queue: a call that finds no free permit is refused immediately.
                .maxWaitDuration(Duration.ZERO)
                .build();
        return Bulkhead.of("carrier", config);
    }
}