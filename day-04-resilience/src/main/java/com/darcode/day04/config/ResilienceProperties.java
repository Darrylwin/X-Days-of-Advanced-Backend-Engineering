package com.darcode.day04.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "resilience")
public record ResilienceProperties(
        @DefaultValue("10") int bulkheadMaxConcurrentCalls,
        @DefaultValue("10") int breakerWindowSize,
        @DefaultValue("5") int breakerMinimumCalls,
        @DefaultValue("50") float breakerFailureRateThreshold,
        @DefaultValue("5s") Duration breakerOpenDuration,
        @DefaultValue("3") int breakerHalfOpenCalls
) {
}
