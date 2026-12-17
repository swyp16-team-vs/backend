package com.swyp.vs.poll.dto.response;

/** totalElements는 status 조건 기준, openCount와 closedCount는 status와 page에 상관없이 내 사연 전체 기준이다. */
public record MyPollListMeta(
        int page, int size, long totalElements, long openCount, long closedCount, boolean hasNext) {}
