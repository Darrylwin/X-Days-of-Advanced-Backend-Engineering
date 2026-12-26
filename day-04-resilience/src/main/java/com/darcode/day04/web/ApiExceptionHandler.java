package com.darcode.day04.web;

import com.darcode.day04.exception.ApiException;
import com.darcode.day04.exception.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Single place where errors become HTTP responses (RFC 9457 problem details).
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ApiException.class)
    ProblemDetail handle(ApiException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusFor(ex.getErrorCode()), ex.getMessage());
        problem.setProperty("code", ex.getErrorCode().name());
        return problem;
    }

    private static HttpStatus statusFor(ErrorCode code) {
        return switch (code) {
            case CARRIER_TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case CARRIER_ERROR -> HttpStatus.BAD_GATEWAY;
            case CIRCUIT_OPEN, BULKHEAD_FULL -> HttpStatus.SERVICE_UNAVAILABLE;
        };
    }
}