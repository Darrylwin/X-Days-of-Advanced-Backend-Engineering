package com.darcode.day03.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declared on the broker the first time the application connects to it.
 */
@Configuration
class RabbitTopologyConfig {

    @Bean
    DirectExchange ordersExchange() {
        return new DirectExchange(Topology.ORDERS_EXCHANGE);
    }

    // Durable: the queue and its (persistent) messages survive a broker restart.
    @Bean
    Queue orderEventsQueue() {
        return QueueBuilder.durable(Topology.ORDER_EVENTS_QUEUE).build();
    }

    @Bean
    Binding orderEventsBinding(DirectExchange ordersExchange, Queue orderEventsQueue) {
        return BindingBuilder.bind(orderEventsQueue).to(ordersExchange).with(OrderCreatedEvent.TYPE);
    }
}