package com.darcode.day04.service;

import com.darcode.day04.carrier.CarrierClient;
import com.darcode.day04.domain.Quote;
import com.darcode.day04.exception.ApiException;
import com.darcode.day04.exception.ErrorCode;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;

import java.util.function.Supplier;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Timeouts (client configuration) + a bulkhead + a circuit breaker around the carrier call.
 */
@Service
@Profile("resilient")
class ResilientQuoteService implements QuoteService {

    private final CarrierClient carrier;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;

    ResilientQuoteService(CarrierClient carrier, CircuitBreaker carrierCircuitBreaker, Bulkhead carrierBulkhead) {
        this.carrier = carrier;
        this.circuitBreaker = carrierCircuitBreaker;
        this.bulkhead = carrierBulkhead;
    }

    @Override
    public Quote getQuote(String parcelId) {
        // Inner: the circuit breaker. It only sees calls that were really attempted.
        Supplier<Quote> breakerProtected =
                CircuitBreaker.decorateSupplier(circuitBreaker, () -> carrier.fetchQuote(parcelId));

        // Outer: the bulkhead. A call it refuses never counts as a failure for the breaker, and a call
        // refused by an open circuit gives its permit back immediately.
        Supplier<Quote> guarded = Bulkhead.decorateSupplier(bulkhead, breakerProtected);

        try {
            return guarded.get();
        } catch (BulkheadFullException e) {
            throw new ApiException(ErrorCode.BULKHEAD_FULL, "Too many concurrent calls to the carrier.", e);
        } catch (CallNotPermittedException e) {
            throw new ApiException(ErrorCode.CIRCUIT_OPEN, "The carrier circuit is open: calls are refused for now.", e);
        }
    }
}