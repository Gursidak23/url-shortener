package com.moonshot.urlshortener.exception;

public class NotFoundException extends RuntimeException {

    public NotFoundException(String shortCode) {
        super("No active URL found for code: " + shortCode);
    }
}
