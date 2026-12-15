package com.swyp.vs.member.dto.response;

public record ChangeProfileImageResponse(int imgProfile) {

    public static ChangeProfileImageResponse from(int imgProfile) {
        return new ChangeProfileImageResponse(imgProfile);
    }
}
