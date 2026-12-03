package com.example.supportchat.chat.protocol.event;

public enum EventType {
    MESSAGE,
    MEMBER_JOINED,
    MEMBER_LEFT,
    TYPING,
    HANDOVER_REQUESTED,
    CHANNEL_ENDED,
    SYSTEM;

    public boolean isPersistent(){
        return this != TYPING;
    }

    public boolean isUserSendable(){
        return this == MESSAGE || this == TYPING;
    }
}
