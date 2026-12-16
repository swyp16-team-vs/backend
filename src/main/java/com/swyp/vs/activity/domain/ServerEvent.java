package com.swyp.vs.activity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.Arrays;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 서버 판단에 쓰는 이벤트 기록. 현재는 사연 등록의 멱등 키와 요청 본문 해시를 담는 데만 쓴다. 본문, 자유 입력, IP, 토큰은 기록하지 않는다.
 * 투표 이벤트용 {@code vote_id}, 판결값 열은 아직 매핑하지 않았다.
 */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServerEvent {

    public static final String POLL_CREATED = "POLL_CREATED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long memberId;

    private Long deviceId;

    private Long pollId;

    @Column(length = 40, nullable = false, updatable = false)
    private String eventType;

    @Column(length = 191, nullable = false, updatable = false)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(length = 32, updatable = false)
    private byte[] requestHash;

    @Column(length = 40, updatable = false)
    private String category;

    @Column(nullable = false, updatable = false)
    private Instant occurredAt;

    public static ServerEvent pollCreated(
            long memberId,
            long deviceId,
            long pollId,
            String category,
            String idempotencyKey,
            byte[] requestHash,
            Instant now) {
        ServerEvent event = new ServerEvent();
        event.memberId = memberId;
        event.deviceId = deviceId;
        event.pollId = pollId;
        event.eventType = POLL_CREATED;
        event.idempotencyKey = idempotencyKey;
        event.requestHash = requestHash.clone();
        event.category = category;
        event.occurredAt = now;
        return event;
    }

    public boolean hasSameRequest(byte[] hash) {
        return Arrays.equals(requestHash, hash);
    }
}
