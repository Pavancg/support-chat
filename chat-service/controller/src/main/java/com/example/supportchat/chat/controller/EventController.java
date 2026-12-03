package com.example.supportchat.chat.controller;


import com.example.supportchat.chat.biz.event.EventService;
import com.example.supportchat.chat.protocol.event.CreateEventRequest;
import com.example.supportchat.chat.protocol.event.EventPage;
import com.example.supportchat.chat.protocol.event.EventResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping(path = "/v1/channels/{channelId}/events", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Events", description = "Message and history")
public class EventController {

    private final EventService events;

    @Operation(summary = "Append an event. Idempotent on eventId: a repeat returns the original with 200.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<EventResponse> append(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable Long channelId,
                                                @Valid @RequestBody CreateEventRequest request){
        EventService.AppendResult result = events.append(Callers.from(jwt), channelId, request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.event());
    }

    @Operation(summary = "History, newest first, keyset-paginated by sequence")
    @GetMapping
    public EventPage history(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long channelId,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit){

        return events.history(Callers.from(jwt), channelId, before, limit);
    }

}


