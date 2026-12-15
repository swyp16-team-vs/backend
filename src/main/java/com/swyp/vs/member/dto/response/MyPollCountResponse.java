package com.swyp.vs.member.dto.response;

public record MyPollCountResponse(int pollCount) {

    public static MyPollCountResponse from(int pollCount) {
        return new MyPollCountResponse(pollCount);
    }
}
