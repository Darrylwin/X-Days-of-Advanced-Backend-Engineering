package com.darcode.day03.web.dto;

import jakarta.validation.constraints.Positive;

public record CreateOrderRequest(@Positive long customerId, @Positive long amountCents) {
}