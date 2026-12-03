package com.example.supportchat.assistant.chatservice;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Creates the short-lived token this service presents to chat-service: subject "assistant-service", role SERVICE,
 * signed with the shared secret (HS256). Written by hand to show what a JWT is:
 * base64url(header) + "." + base64url(claims) + "." + base64url(HMAC-SHA256 of the first two parts).
 */
@Component
public class ServiceTokenFactory {

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final long TTL_SECONDS = 300;

    private final byte[] secret;
    private final ObjectMapper json;

    public ServiceTokenFactory(@Value("${chat-service.service-jwt-secret}") String secret, ObjectMapper json) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.json = json;
    }

    public String create() {
        long now = Instant.now().getEpochSecond();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", "assistant-service");
        claims.put("sub", "assistant-service");
        claims.put("roles", List.of("SERVICE"));
        claims.put("iat", now);
        claims.put("exp", now + TTL_SECONDS);
        try {
            String signingInput = B64.encodeToString(json.writeValueAsBytes(header))
                    + "." + B64.encodeToString(json.writeValueAsBytes(claims));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] signature = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            return signingInput + "." + B64.encodeToString(signature);
        } catch (JsonProcessingException | GeneralSecurityException e) {
            throw new IllegalStateException("Could not create the service token", e);
        }
    }
}
