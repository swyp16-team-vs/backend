package com.swyp.vs.vote.service;

import com.swyp.vs.vote.dto.response.TodayVoteResponse;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TodayVoteQueryService {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final Clock clock;
    private final VoteRepository voteRepository;

    @Transactional(readOnly = true)
    public TodayVoteResponse getToday() {
        // 같은 요청 시각에서 KST 자정을 계산해 UTC로 저장한 created_at과 비교한다.
        Instant now = clock.instant();
        Instant start = now.atZone(KST).toLocalDate().atStartOfDay(KST).toInstant();
        return new TodayVoteResponse(voteRepository.countByCreatedAtBetween(start, now));
    }
}
