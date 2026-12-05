package com.darcode.day03.web.dto;

import com.darcode.day03.domain.CustomerOrder;

import java.time.Instant;

public record OrderResponse(
        long orderId,
        long customerId,
        long amountCents,
        Instant createdAt
) {
    public static OrderResponse from(CustomerOrder order) {
        return new OrderResponse(
                order.getId(), order.getCustomerId(), order.getAmountCents(), order.getCreatedAt()
        );
    }
}
