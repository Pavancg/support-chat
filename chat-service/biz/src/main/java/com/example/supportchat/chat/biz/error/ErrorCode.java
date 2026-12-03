package com.example.supportchat.chat.biz.error;

public enum ErrorCode {


    //validation -> 400
    INVALID_EXPERIENCE_ID("invalid.experience.id", Category.VALIDATION),
    INVALID_ROLE_ID("invalid.role.id", Category.VALIDATION),
    INVALID_MEMBERS("invalid.members", Category.VALIDATION),

    // auth -> 401 / 403
    INVALID_SESSION("invalid.session", Category.UNAUTHENTICATED),
    INVALID_PERMISSION("invalid.permission", Category.FORBIDDEN),

    // not found -> 404
    CHANNEL_NOT_FOUND("channel.not.found", Category.NOT_FOUND),
    MEMBER_NOT_FOUND("member.not.found", Category.NOT_FOUND),

    // state conflicts -> 409
    CHANNEL_NOT_ACTIVE("channel.not.active", Category.CONFLICT),
    MEMBER_ALREADY_EXISTS("member.already.exists", Category.CONFLICT),
    CONVERSATION_ALREADY_EXISTS("conversation.already.exists", Category.CONFLICT),

    // downstream/ conflicts -> 409
    DOWNSTREAM_ERROR("downstream.client.request.error", Category.DOWNSTREAM),
    SYSTEM_ERROR("system.error", Category.INTERNAL),

    INVALID_EVENT("invalid.event", Category.VALIDATION),
    NOT_A_MEMBER("not.a.member", Category.FORBIDDEN);

    public enum Category{
        VALIDATION(400),
        UNAUTHENTICATED(401),
        FORBIDDEN(403),
        NOT_FOUND(404),
        CONFLICT(409),
        DOWNSTREAM(502),
        INTERNAL(500);

        private final int httpStatus;

        Category(int httpStatus){
            this.httpStatus = httpStatus;
        }

        public int httpStatus(){
            return  httpStatus;
        }
    }

    private final String code;
    private final Category category;

    ErrorCode(String code, Category category) {
        this.code = code;
        this.category = category;
    }

    public String code(){
        return code;
    }

    public Category category(){
        return category;
    }

    public int httpStatus(){
        return category.httpStatus();
    }

}
