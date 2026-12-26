package com.darcode.day04.exception;

/**
 * Error codes. Mapping to HTTP statuses is a web concern and lives in the web layer.
 */
public enum ErrorCode {
    /**
     * The carrier did not answer within the configured timeout.
     */
    CARRIER_TIMEOUT,
    /**
     * The carrier was unreachable or answered with an error.
     */
    CARRIER_ERROR,
    /**
     * The circuit breaker is open: the call was refused without reaching the carrier.
     */
    CIRCUIT_OPEN,
    /**
     * Too many calls to the carrier were already in flight: the call was refused.
     */
    BULKHEAD_FULL
}