package com.swyp.vs.reward.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원의 KST 날짜별 출석. 행은 INSERT IGNORE로만 만든다. */
@Getter
@Entity
@Table(name = "attendance")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attendance {

    @EmbeddedId
    private Id id;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Getter
    @Embeddable
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class Id implements Serializable {

        @Column(name = "member_id", nullable = false)
        private Long memberId;

        @Column(name = "kst_date", nullable = false)
        private LocalDate kstDate;

        public Id(long memberId, LocalDate kstDate) {
            this.memberId = memberId;
            this.kstDate = kstDate;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Id that && memberId.equals(that.memberId) && kstDate.equals(that.kstDate);
        }

        @Override
        public int hashCode() {
            return 31 * memberId.hashCode() + kstDate.hashCode();
        }
    }
}
