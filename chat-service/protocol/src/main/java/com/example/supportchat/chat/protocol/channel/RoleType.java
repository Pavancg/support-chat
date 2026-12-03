package com.example.supportchat.chat.protocol.channel;

public enum RoleType {

    CUSTOMER(1),
    AGENT(2),
    ADMIN(3),
    OBSERVER(4),
    ASSISTANT(5);

    private final int id;

    RoleType(int id){
        this.id = id;
    }

    public int id(){
        return id;
    }

    public static RoleType fromId(int id){
        for(RoleType role: values()){
            if(role.id == id){
                return role;
            }
        }
        throw new IllegalArgumentException("Unknown role id: "+id);
    }

}
