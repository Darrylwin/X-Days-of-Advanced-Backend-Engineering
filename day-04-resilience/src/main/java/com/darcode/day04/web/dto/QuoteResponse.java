package com.darcode.day04.web.dto;

import com.darcode.day04.domain.Quote;

public record QuoteResponse(String parcelId, long priceCents) {

    public static QuoteResponse from(Quote quote) {
        return new QuoteResponse(quote.parcelId(), quote.priceCents());
    }
}