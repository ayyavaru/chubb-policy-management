package com.chubb.policy.application;

public class PolicyNotFoundException extends RuntimeException {
    public PolicyNotFoundException(Object id) {
        super("Policy not found: " + id);
    }
}
