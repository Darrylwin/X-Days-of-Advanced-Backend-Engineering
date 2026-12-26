package com.darcode.day04.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "carrier")
public record CarrierProperties(
        @DefaultValue("http://localhost:9090") String baseUrl,
        @DefaultValue("1s") Duration connectTimeout,
        @DefaultValue("1s") Duration readTimeout
) {
}
