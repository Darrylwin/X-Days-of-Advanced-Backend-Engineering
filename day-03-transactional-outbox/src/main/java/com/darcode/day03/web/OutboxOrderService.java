package com.darcode.day03.web;

import com.darcode.day03.domain.CustomerOrder;
import com.darcode.day03.domain.OutboxEvent;
import com.darcode.day03.messaging.OrderCreatedEvent;
import com.darcode.day03.repository.CustomerOrderRepository;
import com.darcode.day03.repository.OutboxEventRepository;
import com.darcode.day03.service.CreateOrderCommand;
import com.darcode.day03.service.OrderService;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("outbox")
public class OutboxOrderService implements OrderService {

    private final CustomerOrderRepository orders;
    private final OutboxEventRepository outboxEvents;

    public OutboxOrderService(CustomerOrderRepository orders, OutboxEventRepository outboxEvents) {
        this.orders = orders;
        this.outboxEvents = outboxEvents;
    }

    @Override
    public CustomerOrder create(CreateOrderCommand command) {
        CustomerOrder order = orders.save(CustomerOrder.create(command.customerId(), command.amountCents()));

        OrderCreatedEvent event = OrderCreatedEvent.from(order);
        outboxEvents.save(OutboxEvent.create(OrderCreatedEvent.TYPE, order.getId(), event.toJson()));

        return order;
    }
}
