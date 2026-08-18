package com.moonshot.urlshortener.exception;

public class InvalidUrlException extends RuntimeException {

    public InvalidUrlException(String url) {
        super("Invalid URL (must be an absolute http/https URL): " + url);
    }
}
