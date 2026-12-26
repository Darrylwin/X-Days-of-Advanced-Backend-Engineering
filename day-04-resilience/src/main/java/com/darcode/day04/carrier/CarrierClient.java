package com.darcode.day04.carrier;

import com.darcode.day04.domain.Quote;

/**
 * The outbound call to the carrier's API: the dependency that will turn slow.
 */
public interface CarrierClient {

    Quote fetchQuote(String parcelId);
}