package com.darcode.day03.service;

public record CreateOrderCommand(long customerId, long amountCents) {
}