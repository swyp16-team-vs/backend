package com.swyp.vs.poll;

import java.util.Optional;

/** 다른 도메인이 사연을 조회하는 통로. */
public interface PollQuery {

    Optional<PollSummary> findBySlug(String slug);

    // 내가 쓴 사연 개수
    int countPublicPollsByAuthorId(long memberId);
}
