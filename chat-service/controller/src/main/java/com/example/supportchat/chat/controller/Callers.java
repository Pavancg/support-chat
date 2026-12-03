package com.example.supportchat.chat.controller;

import com.example.supportchat.chat.biz.common.Caller;
import java.util.List;
import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;

/** Builds a Caller from the validated JWT: subject plus the "roles" claim. */
final class Callers {

    private Callers() {
    }

    static Caller from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return new Caller(jwt.getSubject(), roles == null ? Set.of() : Set.copyOf(roles));
    }
}
