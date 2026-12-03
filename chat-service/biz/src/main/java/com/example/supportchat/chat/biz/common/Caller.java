package com.example.supportchat.chat.biz.common;

import java.util.Set;

/**
 * Who is making the request: the token subject plus its system roles (the JWT "roles" claim).
 * Per-channel roles (customer, agent...) come from membership, not from here.
 */
public record Caller(String userId, Set<String> roles) {

    /** System role for backend services (e.g. assistant-service) that manage channels on behalf of users. */
    public static final String SERVICE = "SERVICE";

    public Caller {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public Caller(String userId) {
        this(userId, Set.of());
    }

    public boolean isService() {
        return roles.contains(SERVICE);
    }
}
