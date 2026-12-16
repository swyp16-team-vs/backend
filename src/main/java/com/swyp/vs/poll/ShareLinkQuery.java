package com.swyp.vs.poll;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShareLinkQuery {

    private final JdbcClient jdbcClient;

    public record Attribution(long shareLinkId, long shareMemberId) {}

    /**
     * 이번 투표가 이 사연의 공유링크를 타고 들어왔을 때, 어떤 링크이고 누가 공유했는지를 반환
     */
    public Optional<Attribution> findAttribution(long pollId, String ref) {

        // ref 가 없으면 무시
        if (ref == null || ref.isBlank() || ref.length() > 128) {
            return Optional.empty();
        }

        // sql 로 이 사연에 해당하는 링크를 찾고, 그 링크를 공유한 사람의 ID를 찾는다.
        // CAST(:ref AS BINARY) = 토큰의 대소문자까지 정확하게 비교
        return jdbcClient
                .sql("""
                        SELECT id, sharer_member_id
                        FROM share_link
                        WHERE poll_id = :pollId
                          AND token = CAST(:ref AS BINARY)
                          AND sharer_member_id IS NOT NULL
                        """)
                .param("pollId", pollId)
                .param("ref", ref)
                .query((rs, rowNum) -> new Attribution( // 찾은 DB 행을 자바 객체로 바꾼다.
                        rs.getLong("id"), rs.getLong("sharer_member_id")))
                .optional();
    }
}
