package com.swyp.vs.reward;

/** 포인트가 적립된 뒤 발행한다. 같은 트랜잭션에서 받아 레벨 승급에 쓴다. */
public record PointsAccruedEvent(long memberId, int totalPoints) {}
