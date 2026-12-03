package com.example.supportchat.chat.controller;

import com.example.supportchat.chat.biz.handover.HandoverService;
import com.example.supportchat.chat.protocol.handover.HandoverRequest;
import com.example.supportchat.chat.protocol.handover.HandoverResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/v1/handovers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Handovers", description = "AI-to-human handover (service-to-service)")
public class HandoverController {

    private final HandoverService handovers;

    @Operation(summary = "Take over a conversation from the AI service. SERVICE only. Safe to retry: "
            + "the same conversationId returns the same channel (201 first time, 200 on a repeat).")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<HandoverResponse> accept(@AuthenticationPrincipal Jwt jwt,
                                                   @Valid @RequestBody HandoverRequest request) {
        HandoverResponse response = handovers.accept(Callers.from(jwt), request);
        return ResponseEntity.status(response.created() ? HttpStatus.CREATED : HttpStatus.OK).body(response);
    }
}
