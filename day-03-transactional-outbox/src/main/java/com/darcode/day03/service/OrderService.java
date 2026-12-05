package com.darcode.day03.service;

import com.darcode.day03.domain.CustomerOrder;

public interface OrderService {

    CustomerOrder create(CreateOrderCommand command);
}