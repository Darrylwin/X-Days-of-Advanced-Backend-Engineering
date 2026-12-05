package com.darcode.day03.service;

import com.darcode.day03.domain.CustomerOrder;
import com.darcode.day03.messaging.EventPublisher;
import com.darcode.day03.messaging.OrderCreatedEvent;
import com.darcode.day03.repository.CustomerOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * The bug: the order is committed, then the event is published, in two different systems with
 * nothing tying them together. If the publication fails, the failure is logged and forgotten.
 */
@Service
@Profile("naive")
public class NaiveOrderService implements OrderService {

    private static final Logger logger = LoggerFactory.getLogger(NaiveOrderService.class);

    private final CustomerOrderRepository orders;
    private final EventPublisher publisher;

    public NaiveOrderService(CustomerOrderRepository orders, EventPublisher publisher) {
        this.orders = orders;
        this.publisher = publisher;
    }

    // Deliberately NOT @Transactional: save() runs in its own transaction and commits when it returns.
    @Override
    public CustomerOrder create(CreateOrderCommand command) {
        CustomerOrder order = orders.save(CustomerOrder.create(command.customerId(), command.amountCents()));

        try {
            OrderCreatedEvent event = OrderCreatedEvent.from(order);
            publisher.publish(UUID.randomUUID(), OrderCreatedEvent.TYPE, event.toJson());
        } catch (AmqpException e) {
            // "We must not fail the order because the broker is down." Nothing will ever republish this.
            logger.error("Order {} saved but its event could not be published", order.getId(), e);

        }
        return order;
    }
}
