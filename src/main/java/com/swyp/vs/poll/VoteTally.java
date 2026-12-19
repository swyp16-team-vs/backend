package com.swyp.vs.poll;

/** 사연별 전체 투표 수와 판결 점수 합계. 중립인 5점도 포함한다. */
public record VoteTally(long total, long scoreSum) {

    public static final VoteTally EMPTY = new VoteTally(0, 0);
}
