package com.swyp.vs.member.dto.response;

public record IssueNicknameCandidateResponse(String nickname) {

    public static IssueNicknameCandidateResponse from(String nickname) {
        return new IssueNicknameCandidateResponse(nickname);
    }
}
