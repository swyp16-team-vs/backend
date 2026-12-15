package com.swyp.vs.poll.domain;

/** 사연 등록, 내용 수정에서 PENDING 판결을 저장한 트랜잭션 안에서 발행한다. 커밋 뒤에 생성을 시작한다. */
public record AiVerdictRequested(long pollId) {}
