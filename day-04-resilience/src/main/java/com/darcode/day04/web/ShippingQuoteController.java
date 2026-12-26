package com.darcode.day04.web;

import com.darcode.day04.service.QuoteService;
import com.darcode.day04.web.dto.QuoteResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ShippingQuoteController {

    private final QuoteService quoteService;

    public ShippingQuoteController(QuoteService quoteService) {
        this.quoteService = quoteService;
    }

    @GetMapping("/shipping-quotes/{parcelId}")
    public QuoteResponse get(@PathVariable String parcelId) {
        return QuoteResponse.from(quoteService.getQuote(parcelId));
    }
}