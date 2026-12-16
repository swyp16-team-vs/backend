package com.swyp.vs.vote.repository;

import com.swyp.vs.vote.domain.OtherOpinion;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OtherOpinionRepository extends JpaRepository<OtherOpinion, Long> {
    interface OpinionPreview {
        String getOpinionId();

        String getSide();

        String getNickname();

        String getBody();

        LocalDateTime getCreatedAt();
    }

    // 기타 의견 최신 3개 조회
    // o.member_id 로 LEFT JOIN -> 닉네임 보여주기. 닉네임을 바꾸면 바꾼 걸로 갱신해서 보여줄 수 있다.
    @Query(value = """
            SELECT o.public_id AS opinionId,
                   CASE
                       WHEN v.decision_value > 5 THEN 'A'
                       WHEN v.decision_value < 5 THEN 'B'
                       ELSE 'NEUTRAL'
                   END AS side,
                   COALESCE(m.nickname, '비회원') AS nickname,
                   o.body AS body,
                   o.created_at AS createdAt
            FROM other_opinion o
            JOIN vote v ON v.id = o.vote_id
            LEFT JOIN `member` m ON m.id = o.member_id
            WHERE v.poll_id = :pollId
              AND o.visibility = 'PUBLIC'
            ORDER BY o.created_at DESC, o.vote_id DESC
            LIMIT 3
            """, nativeQuery = true)
    List<OpinionPreview> findLatestPublicOpinions(@Param("pollId") long pollId);

    // 기타의견 갯수
    @Query(value = """
            SELECT COUNT(*)
            FROM other_opinion o
            JOIN vote v ON v.id = o.vote_id
            WHERE v.poll_id = :pollId
              AND o.visibility = 'PUBLIC'
            """, nativeQuery = true)
    long countPublicOpinions(@Param("pollId") long pollId);
}
