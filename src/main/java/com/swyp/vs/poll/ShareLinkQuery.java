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

    /** @param sharerMemberId 익명 공유자면 null */
    public record Attribution(long shareLinkId, Long sharerMemberId, long sharerDeviceId) {

        /** 공유자가 자기 링크로 들어와 한 투표인지. 글쓴이 보상과 공유 메신저에서 뺀다. */
        public boolean isSharer(Long voterMemberId, long voterDeviceId) {
            return sharerDeviceId == voterDeviceId || (voterMemberId != null && voterMemberId.equals(sharerMemberId));
        }
    }

    /**
     * 이번 투표가 이 사연의 공유링크를 타고 들어왔을 때, 어떤 링크이고 누가 공유했는지를 반환한다.
     * 글쓴이 보상은 공유자 로그인과 무관하므로 익명 공유자 링크도 인정한다.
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
                        SELECT id, sharer_member_id, sharer_device_id
                        FROM share_link
                        WHERE poll_id = :pollId
                          AND token = CAST(:ref AS BINARY)
                        """)
                .param("pollId", pollId)
                .param("ref", ref)
                .query((rs, rowNum) -> new Attribution( // 찾은 DB 행을 자바 객체로 바꾼다.
                        rs.getLong("id"), rs.getObject("sharer_member_id", Long.class), rs.getLong("sharer_device_id")))
                .optional();
    }
}
