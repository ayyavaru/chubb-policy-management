package com.chubb.policy.claims.api;

/** No (valid) caller identity on the request. HTTP 401. */
public class MissingIdentityException extends RuntimeException {
    public MissingIdentityException(String message) {
        super(message);
    }
}
