package com.swyp.vs.vote.service;

import com.swyp.vs.poll.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollVoteQueryService implements PollVoteReader {
    private final JdbcClient db;

    @Override
    public Map<Long, VoteTally> tally(Collection<Long> pollIds) {
        if (pollIds.isEmpty()) return Map.of();
        return db.sql("""
                SELECT poll_id, COUNT(*), SUM(decision_value > 5), SUM(decision_value < 5)
                FROM vote WHERE poll_id IN (:ids) GROUP BY poll_id
                """).param("ids", pollIds).query(rs -> {
            Map<Long, VoteTally> counts = new HashMap<>();
            while (rs.next()) counts.put(rs.getLong(1), new VoteTally(rs.getLong(2), rs.getLong(3), rs.getLong(4)));
            return counts;
        });
    }

    @Override
    public Set<Long> findVotedPollIds(Viewer viewer) {
        return db.sql("SELECT DISTINCT poll_id FROM vote WHERE member_id = ? OR device_id = ?")
                .params(viewer.memberId(), viewer.deviceId())
                .query(Long.class)
                .set();
    }

    @Override
    public Set<Long> findPassedPollIds(Viewer viewer) {
        if (viewer.deviceId() == null) return Set.of();
        return db.sql("SELECT poll_id FROM poll_pass WHERE device_id = ?")
                .param(viewer.deviceId())
                .query(Long.class)
                .set();
    }
}
