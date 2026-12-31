package com.swyp.vs.vote.repository;

import com.swyp.vs.vote.domain.OtherOpinion;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OtherOpinionRepository extends JpaRepository<OtherOpinion, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OtherOpinion o where o.publicId = :publicId")
    Optional<OtherOpinion> findByPublicIdForUpdate(@Param("publicId") String publicId);

    /** 익명 투표를 회원에게 연결할 때 그 투표의 의견도 연결한다. 탈퇴하면 FK 연쇄 삭제로 함께 지워진다. */
    @Modifying(flushAutomatically = true)
    @Query("update OtherOpinion o set o.memberId = :memberId where o.voteId = :voteId and o.memberId is null")
    int linkMember(@Param("voteId") long voteId, @Param("memberId") long memberId);

    // opinion 내용
    interface OpinionPreview {
        String getOpinionId();

        String getSide();

        String getNickname();

        Long getJurorNumber();

        String getBody();

        LocalDateTime getCreatedAt();
    }
    // 커서
    interface OpinionCursorPosition {
        LocalDateTime getCreatedAt();

        long getVoteId();
    }

    // decision_value는 양자택일에서 A=10, B=0이고 정도형에서 5가 중립이다.
    String OPINION_COLUMNS = """
            SELECT o.public_id AS opinionId,
                   CASE
                       WHEN v.decision_value > 5 THEN 'A'
                       WHEN v.decision_value < 5 THEN 'B'
                       ELSE 'NEUTRAL'
                   END AS side,
                   o.juror_number AS jurorNumber,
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

    /**모두보기 - 처음이 아닌 요청에서 사용, cursor 없이 호출 */
    @Query(value = OPINION_COLUMNS + PUBLIC_OPINIONS_FROM + LATEST_FIRST + "LIMIT :fetchSize", nativeQuery = true)
    List<OpinionPreview> findFirstPublicOpinions(@Param("pollId") long pollId, @Param("fetchSize") int fetchSize);

    /**모두보기 - 처음이 아닌 요청에서 사용,
     * 프론트가 보낸 cursor 로 직전 페이지가 어디서 끝났는지 파악*/
    @Query(value = """
        SELECT o.created_at AS createdAt, o.vote_id AS voteId
        FROM other_opinion o
        JOIN vote v ON v.id = o.vote_id
        WHERE v.poll_id = :pollId AND o.public_id = :publicId

    """, nativeQuery = true)
    Optional<OpinionCursorPosition> findCursorPosition(
            @Param("pollId") long pollId, @Param("publicId") String publicId);

    /**모두보기 - 처음이 아닌 요청에서 사용,
     * 위의 메서드에서 찾은 위치를 기준으로 그 다음 의견을 조회한다.*/
    @Query(value = OPINION_COLUMNS + PUBLIC_OPINIONS_FROM + """
                AND (
                    o.created_at < :cursorCreatedAt
                    OR (o.created_at = :cursorCreatedAt
                    AND o.vote_id < :cursorVoteId)
                )
                """ + LATEST_FIRST + "LIMIT :fetchSize", nativeQuery = true)
    List<OpinionPreview> findPublicOpinionsAfter(
            @Param("pollId") long pollId,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorVoteId") long cursorVoteId,
            @Param("fetchSize") int fetchSize);
}
