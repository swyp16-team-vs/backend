package com.swyp.vs.vote.service;

import java.time.Instant;

/**
 * 투표가 저장됐다. 커밋 뒤 글쓴이 보상과 공유 유입 기록에 쓴다.
 *
 * @param authorId 글쓴이가 탈퇴했으면 null
 * @param sharerMemberId 공유 유입이 아니거나 익명 공유자면 null
 * @param shareInflow 공유 링크로 들어왔고 공유자 본인 기기나 계정의 투표가 아니다
 */
record AuthorRewardRequested(
        long voteId,
        long pollId,
        long voterDeviceId,
        Instant votedAt,
        Long authorId,
        Long sharerMemberId,
        boolean shareInflow,
        long totalVotes) {}
