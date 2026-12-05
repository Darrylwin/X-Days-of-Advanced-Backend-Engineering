package com.darcode.day03.web;

import com.darcode.day03.domain.CustomerOrder;
import com.darcode.day03.service.CreateOrderCommand;
import com.darcode.day03.service.OrderService;
import com.darcode.day03.web.dto.CreateOrderRequest;
import com.darcode.day03.web.dto.OrderResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request) {
        CustomerOrder order = orderService.create(
                new CreateOrderCommand(request.customerId(), request.amountCents())
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.from(order));
    }
}
