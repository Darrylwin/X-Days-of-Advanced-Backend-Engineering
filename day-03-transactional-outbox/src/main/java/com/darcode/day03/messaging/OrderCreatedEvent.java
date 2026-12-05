package com.darcode.day03.messaging;

import com.darcode.day03.domain.CustomerOrder;

public record OrderCreatedEvent(long orderId, long customerId, long amountCents) {
    /**
     * Also used as the routing key.
     */
    public static final String TYPE = "order.created";

    public static OrderCreatedEvent from(CustomerOrder order) {
        return new OrderCreatedEvent(order.getId(), order.getCustomerId(),
                order.getAmountCents());
    }

    /**
     * Every field is a number, so no escaping is needed. Replace with your JSON mapper
     * as soon as the payload gets a text field.
     */
    public String toJson() {
        return "{\"orderId\":%d,\"customerId\":%d,\"amountCents\":%d}"
                .formatted(orderId, customerId, amountCents);
    }
}
