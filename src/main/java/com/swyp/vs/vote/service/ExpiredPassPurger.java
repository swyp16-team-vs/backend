package com.swyp.vs.vote.service;

import com.swyp.vs.poll.PollQuery;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 마감한 사연의 패스 기록을 지운다. 패스는 다음 사연 순서에만 쓰고 마감한 사연은 후보에서 빠진다. 지표용 패스 이벤트는 따로 남는다. */
@Component
@RequiredArgsConstructor
public class ExpiredPassPurger {

    private static final int POLL_PAGE_SIZE = 500;
    private static final int DELETE_BATCH_SIZE = 1000;

    private final JdbcClient db;
    private final PollQuery polls;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${vs.purge.expired-pass-delay:PT1H}",
            initialDelayString = "${vs.purge.initial-delay:PT5M}")
    public void purge() {
        Instant now = clock.instant();
        long lastPollId = 0;
        List<Long> pollIds;
        while (!(pollIds = findPassedPollIdsAfter(lastPollId)).isEmpty()) {
            polls.findExpiredIds(pollIds, now).forEach(this::deletePasses);
            lastPollId = pollIds.getLast();
        }
    }

    private List<Long> findPassedPollIdsAfter(long lastPollId) {
        return db.sql("""
                SELECT DISTINCT poll_id FROM poll_pass
                WHERE poll_id > :lastPollId
                ORDER BY poll_id
                LIMIT :pageSize
                """)
                .param("lastPollId", lastPollId)
                .param("pageSize", POLL_PAGE_SIZE)
                .query(Long.class)
                .list();
    }

    /** 한 번에 잠그는 행을 제한하려고 나눠 지운다. */
    private void deletePasses(long pollId) {
        int deleted;
        do {
            deleted = db.sql("DELETE FROM poll_pass WHERE poll_id = :pollId LIMIT :batchSize")
                    .param("pollId", pollId)
                    .param("batchSize", DELETE_BATCH_SIZE)
                    .update();
        } while (deleted == DELETE_BATCH_SIZE);
    }
}
