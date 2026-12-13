package com.swyp.vs.member.dto.response;

import com.swyp.vs.member.domain.Member;

public record ChangeNicknameResponse(String nickname) {
    public static ChangeNicknameResponse from(Member member) {
        return new ChangeNicknameResponse(member.getNickname());
    }
}
