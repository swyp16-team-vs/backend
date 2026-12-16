package com.swyp.vs.moderation.domain;

/** 검토 대상을 기록한 트랜잭션 안에서 발행한다. 커밋 뒤 알림을 보낸다. 본문은 담지 않는다. */
public record ReviewQueued(String slug, String reasonDescription) {}
