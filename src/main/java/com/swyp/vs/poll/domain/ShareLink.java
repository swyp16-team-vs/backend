package com.swyp.vs.poll.domain;

import com.swyp.vs.common.id.RandomIds;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공유자와 사연마다 하나인 공유 토큰. 공유자 기기는 필수이고, 로그인 공유자면 회원도 기록한다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShareLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long pollId;

    @Column(nullable = false, updatable = false)
    private Long sharerDeviceId;

    private Long sharerMemberId;

    @Column(length = 128, nullable = false, updatable = false)
    private String token;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public static ShareLink create(long pollId, long sharerDeviceId, Long sharerMemberId, Instant now) {
        ShareLink link = new ShareLink();
        link.pollId = pollId;
        link.sharerDeviceId = sharerDeviceId;
        link.sharerMemberId = sharerMemberId;
        link.token = RandomIds.generate();
        link.createdAt = now;
        return link;
    }
}
