package com.swyp.vs.poll;

/** 사연의 투표 집계. 패스는 세지 않는다. 정도형의 중립(5점)은 total에만 포함한다. */
public record VoteTally(long total, long aCount, long bCount) {

    public static final VoteTally EMPTY = new VoteTally(0, 0, 0);
}
