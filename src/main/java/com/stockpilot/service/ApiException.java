package com.stockpilot.service;

/** Business error with a clear message for the user, e.g. "Only 3 left in stock". */
public class ApiException extends RuntimeException {
    public ApiException(String message) {
        super(message);
    }
}
