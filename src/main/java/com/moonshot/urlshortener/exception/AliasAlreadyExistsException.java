package com.moonshot.urlshortener.exception;

public class AliasAlreadyExistsException extends RuntimeException {

    public AliasAlreadyExistsException(String alias) {
        super("Short code/alias already in use: " + alias);
    }
}
