package com.swyp.vs.auth.service.oauth;

import java.time.Instant;

// 일단 더미 상태 구현 안된 상태
public interface FirstVoteCredit {
    void linkEligibleVote(long memberId, long deviceId, Instant loginCompletedAt);
}
