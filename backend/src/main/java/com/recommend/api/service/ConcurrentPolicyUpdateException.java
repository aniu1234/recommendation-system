package com.recommend.api.service;

public class ConcurrentPolicyUpdateException extends RuntimeException {

    public ConcurrentPolicyUpdateException(String message) {
        super(message);
    }
}
