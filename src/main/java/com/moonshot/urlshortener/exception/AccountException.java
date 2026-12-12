package com.moonshot.urlshortener.exception;

import org.springframework.http.HttpStatus;

/**
 * A sign-up or sign-in problem the person can fix, with a message written for
 * them. The status says which kind: 400 bad input, 403 sign-up not allowed,
 * 409 username taken, 429 too many attempts.
 */
public class AccountException extends RuntimeException {

    private final HttpStatus status;

    public AccountException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
