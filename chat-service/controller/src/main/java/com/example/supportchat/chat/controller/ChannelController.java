package com.example.supportchat.chat.controller;


import com.example.supportchat.chat.biz.Channel.ChannelService;
import com.example.supportchat.chat.protocol.channel.ChannelResponse;
import com.example.supportchat.chat.protocol.channel.ChannelStatus;
import com.example.supportchat.chat.protocol.channel.CreateChannelRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping(path = "/v1/channels", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Channels", description = "Channel lifecycle")
public class ChannelController {

    private final ChannelService channels;

    @Operation(summary = "Create a channel, optionally with initial members")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ChannelResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateChannelRequest request){
        return channels.create(Callers.from(jwt), request);
    }

    @Operation(summary = "Get a channel by id")
    @GetMapping("/{channelId}")
    public ChannelResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long channelId){
        return channels.get(Callers.from(jwt), channelId);
    }


    @Operation(summary = "Find the channel for a conversationId")
    @GetMapping("/by-conversation/{conversationId}")
    public ChannelResponse byConversation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID conversationId){
        return channels.getByConversation(Callers.from(jwt), conversationId);
    }

    @Operation(summary = "List channels for an experience, filtered by staus (default ACTIVE)")
    @GetMapping
    public List<ChannelResponse> list(@AuthenticationPrincipal Jwt jwt, @RequestParam @NotBlank String experienceId, @RequestParam(defaultValue = "ACTIVE")ChannelStatus status){
        return channels.findByExperience(Callers.from(jwt), experienceId, status);
    }

    @Operation(summary = "End an active channel")
    @PostMapping("/{channelId}/end")
    public ChannelResponse end(@AuthenticationPrincipal Jwt jwt, @PathVariable Long channelId){
        return channels.end(Callers.from(jwt), channelId);
    }
}
