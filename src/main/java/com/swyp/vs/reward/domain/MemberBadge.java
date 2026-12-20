package com.swyp.vs.reward.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원의 뱃지 획득. 행은 INSERT IGNORE로만 만들고, 토스트와 확인 상태는 조건부 UPDATE로만 바꾼다. */
@Getter
@Entity
@Table(name = "member_badge")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberBadge {

    @EmbeddedId
    private Id id;

    @Column(name = "earned_at", nullable = false, updatable = false)
    private Instant earnedAt;

    @Column(name = "is_toasted", nullable = false)
    private boolean toasted;

    @Column(name = "is_seen", nullable = false)
    private boolean seen;

    @Getter
    @Embeddable
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class Id implements Serializable {

        @Column(name = "member_id", nullable = false)
        private Long memberId;

        @Column(name = "badge_id", nullable = false)
        private Long badgeId;

        public Id(long memberId, long badgeId) {
            this.memberId = memberId;
            this.badgeId = badgeId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Id that && memberId.equals(that.memberId) && badgeId.equals(that.badgeId);
        }

        @Override
        public int hashCode() {
            return 31 * memberId.hashCode() + badgeId.hashCode();
        }
    }
}
