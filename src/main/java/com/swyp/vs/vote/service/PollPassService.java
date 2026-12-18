package com.swyp.vs.vote.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class PollPassService {
    private final VoteEligibility eligibility;
    private final JdbcClient db;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void pass(String slug, Long memberId, long deviceId) {

        var target = eligibility.lockEligible(slug, memberId, deviceId);
        // 복합 기본 키로 기기·사연마다 한 행만 유지한다. 패스는 투표 수에 포함되지 않는다.
        db.sql("""
                INSERT INTO poll_pass(device_id, poll_id, last_passed_at)
                VALUES (?, ?, ?) AS incoming
                ON DUPLICATE KEY UPDATE last_passed_at = incoming.last_passed_at
                """)
                .params(
                        deviceId,
                        target.poll().summary().id(),
                        LocalDateTime.ofInstant(target.checkedAt(), ZoneOffset.UTC))
                .update();
    }
}
