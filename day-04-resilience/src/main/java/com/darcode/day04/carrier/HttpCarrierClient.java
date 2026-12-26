package com.darcode.day04.carrier;

import com.darcode.day04.domain.Quote;
import com.darcode.day04.exception.ApiException;
import com.darcode.day04.exception.ErrorCode;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;

import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class HttpCarrierClient implements CarrierClient {

    private final RestClient restClient;

    HttpCarrierClient(RestClient carrierRestClient) {
        this.restClient = carrierRestClient;
    }

    @Override
    public Quote fetchQuote(String parcelId) {
        try {
            // The simulated carrier answers with a plain number of cents.
            String body = restClient.get()
                    .uri("/rates?parcelId={parcelId}", parcelId)
                    .retrieve()
                    .body(String.class);
            if (body == null) {
                throw new ApiException(ErrorCode.CARRIER_ERROR, "The carrier sent an empty answer.", null);
            }
            return new Quote(parcelId, Long.parseLong(body.trim()));
        } catch (ResourceAccessException e) {
            // I/O failure: either the timeout fired, or the carrier could not be reached at all.
            ErrorCode code = isTimeout(e) ? ErrorCode.CARRIER_TIMEOUT : ErrorCode.CARRIER_ERROR;
            throw new ApiException(code, "The carrier call failed: " + e.getMessage(), e);
        } catch (RestClientException | NumberFormatException e) {
            throw new ApiException(ErrorCode.CARRIER_ERROR, "The carrier answered with an error.", e);
        }
    }

    private static boolean isTimeout(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof SocketTimeoutException || current instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}