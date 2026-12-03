package com.example.supportchat.chat.dev;


import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@RestController
@Profile("dev")
@RequiredArgsConstructor
@RequestMapping("/dev")
public class DevTokenController {

    private static final Duration TTL = Duration.ofHours(8);

    private final JwtEncoder encoder;
    private final Clock clock;

    public record TokenRequest(@NotBlank String subject, List<String> roles){
    }

    public record TokenResponse(String accessToken, String tokenType, long expiresIn){}

    @PostMapping("/token")
    public TokenResponse token(@Valid @RequestBody TokenRequest request) {
        Instant now = Instant.now(clock);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("chatService-dev")
                .subject(request.subject())
                .issuedAt(now)
                .expiresAt(now.plus(TTL))
                .claim("roles", request.roles() == null ? List.of() : request.roles())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        return new TokenResponse(token, "Bearer", TTL.toSeconds());
    }
}
