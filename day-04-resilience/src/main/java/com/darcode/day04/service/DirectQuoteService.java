package com.darcode.day04.service;

import com.darcode.day04.carrier.CarrierClient;
import com.darcode.day04.domain.Quote;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Calls the carrier and nothing else. Under "naive" the HTTP client has no timeout at all, under
 * "timeout" it gives up after the read timeout: same code, different client configuration.
 */
@Service
@Profile({"naive", "timeout"})
class DirectQuoteService implements QuoteService {

    private final CarrierClient carrier;

    DirectQuoteService(CarrierClient carrier) {
        this.carrier = carrier;
    }

    @Override
    public Quote getQuote(String parcelId) {
        return carrier.fetchQuote(parcelId);
    }
}