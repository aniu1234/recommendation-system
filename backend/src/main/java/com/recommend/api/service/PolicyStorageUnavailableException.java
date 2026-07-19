package com.recommend.api.service;

public class PolicyStorageUnavailableException extends RuntimeException {

    public PolicyStorageUnavailableException(String message) {
        super(message);
    }

    public PolicyStorageUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
