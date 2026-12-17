package com.swyp.vs.member.dto.response;

public record MemberProfileResponse(
        String nickname,
        int imgProfile,
        int level,
        String levelName,
        int totalPoints,
        String nextLevelName,
        Integer pointsToNextLevel) {}
