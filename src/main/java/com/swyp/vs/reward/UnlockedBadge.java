package com.swyp.vs.reward;

/** 새로 해금된 뱃지. {@code badgeId}는 환경 간 고정된 값이라 프론트가 이미지 매핑에 쓴다. */
public record UnlockedBadge(long badgeId, String name) {}
