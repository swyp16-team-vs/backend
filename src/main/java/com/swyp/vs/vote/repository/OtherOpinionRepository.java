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

    // decision_value는 양자택일에서 A=10, B=0이고 정도형에서 5가 중립이다.
    String OPINION_COLUMNS = """
            SELECT o.public_id AS opinionId,
                   CASE
                       WHEN v.decision_value > 5 THEN 'A'
                       WHEN v.decision_value < 5 THEN 'B'
                       ELSE 'NEUTRAL'
                   END AS side,
                   COALESCE(m.nickname, '비회원') AS nickname,
                   o.body AS body,
                   o.created_at AS createdAt
            """;

    String PUBLIC_OPINIONS_FROM = """
            FROM other_opinion o
            JOIN vote v ON v.id = o.vote_id
            LEFT JOIN `member` m ON m.id = o.member_id
            WHERE v.poll_id = :pollId
              AND o.visibility = 'PUBLIC'
            """;

    // 미리보기와 목록 모두 같은 시각의 의견은 vote_id가 큰 순서로 처리한다.
    String LATEST_FIRST = """
            ORDER BY o.created_at DESC, o.vote_id DESC
            """;

    /**
     * 투표 제출과 판결 결과 조회에 들어가는 최신 공개 의견 최대 3개다.
     * 기존 VoteResultReader가 이 메서드를 그대로 사용한다.
     */
    @Query(value = OPINION_COLUMNS + PUBLIC_OPINIONS_FROM + LATEST_FIRST + "LIMIT 3", nativeQuery = true)
    List<OpinionPreview> findLatestPublicOpinions(@Param("pollId") long pollId);

    /**
     * 커서 위치와 무관하게 해당 사연의 공개 의견 전체를 센다.
     * 닉네임을 읽을 필요가 없으므로 개수 쿼리에는 member 조인이 필요 없다.
     */
    @Query(value = """
            SELECT COUNT(*)
            FROM other_opinion o
            JOIN vote v ON v.id = o.vote_id
            WHERE v.poll_id = :pollId
              AND o.visibility = 'PUBLIC'
            """, nativeQuery = true)
    long countPublicOpinions(@Param("pollId") long pollId);

    /** 모두 보기에서는 미리보기와 같은 정렬로 공개 의견 전체를 조회한다. */
    @Query(value = OPINION_COLUMNS + PUBLIC_OPINIONS_FROM + LATEST_FIRST, nativeQuery = true)
    List<OpinionPreview> findAllPublicOpinions(@Param("pollId") long pollId);
}
