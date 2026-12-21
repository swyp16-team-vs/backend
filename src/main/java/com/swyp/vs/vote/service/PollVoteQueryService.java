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
            SELECT poll_id, COUNT(*) AS total_votes, SUM(decision_value) AS score_sum
            FROM vote
            WHERE poll_id IN (:ids)
            GROUP BY poll_id
            """).param("ids", pollIds).query(rs -> {
            Map<Long, VoteTally> tallies = new HashMap<>();
            while (rs.next()) {
                tallies.put(rs.getLong("poll_id"), new VoteTally(rs.getLong("total_votes"), rs.getLong("score_sum")));
            }
            return tallies;
        });
    }

    @Override
    public long countVotes(long pollId) {
        return db.sql("""
            SELECT COUNT(*)
            FROM vote
            WHERE poll_id = :pollId
            """).param("pollId", pollId).query(Long.class).single();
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
