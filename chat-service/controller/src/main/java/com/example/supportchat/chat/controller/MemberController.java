package com.example.supportchat.chat.controller;

import com.example.supportchat.chat.biz.Channel.MemberShipService;
import com.example.supportchat.chat.protocol.channel.AddMemberRequest;
import com.example.supportchat.chat.protocol.channel.MemberResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/v1/channels/{channelId}/members", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Members", description = "Channel membership and roles")
public class MemberController {

    private final MemberShipService memberShip;

    @Operation(summary = "Add a member. This is how an agent is assigned to a chat.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse add(@AuthenticationPrincipal Jwt jwt, @PathVariable Long channelId, @Valid @RequestBody AddMemberRequest addMemberRequest){
        return memberShip.addMember(Callers.from(jwt), channelId, addMemberRequest);
    }


    @Operation(summary = "Leave a channel. Idempotent: leaving twice returns the member without a new event.")
    @DeleteMapping("/{participantId}")
    public MemberResponse leave(@AuthenticationPrincipal Jwt jwt, @PathVariable Long channelId, @PathVariable String participantId){
        return memberShip.leave(Callers.from(jwt), channelId, participantId);
    }

    @Operation(summary = "List members of a channel in join order")
    @GetMapping
    public List<MemberResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable Long channelId){
        return memberShip.list(Callers.from(jwt), channelId);
    }
}
