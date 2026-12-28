package com.swyp.vs.vote.domain;

import com.swyp.vs.common.id.RandomIds;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "other_opinion")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OtherOpinion {

    @Id
    @Column(name = "vote_id")
    private Long voteId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "public_id", length = 22, nullable = false, updatable = false)
    private String publicId;

    @Column(name = "poll_id", updatable = false)
    private Long pollId;

    @Column(name = "juror_number", updatable = false)
    private Long jurorNumber;

    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "device_id")
    private Long deviceId;

    @Column(name = "body", columnDefinition = "LONGTEXT", nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "visibility", length = 16, nullable = false)
    private OtherOpinionVisibility visibility;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static OtherOpinion create(
            long voteId, long pollId, Long memberId, long deviceId, long jurorNumber, String body, Instant now) {

        if (jurorNumber < 1) {
            throw new IllegalArgumentException("배심원 번호는 1 이상이어야 합니다.");
        }

        OtherOpinion opinion = new OtherOpinion();
        opinion.voteId = voteId;
        opinion.pollId = pollId;
        opinion.publicId = RandomIds.generate();
        opinion.memberId = memberId;
        opinion.deviceId = deviceId;
        opinion.jurorNumber = jurorNumber;
        opinion.body = Objects.requireNonNull(body);
        opinion.visibility = OtherOpinionVisibility.PUBLIC;
        opinion.createdAt = Objects.requireNonNull(now);
        return opinion;
    }

    /** 공개 상태면 숨기고 true를 돌려준다. 이미 숨김이나 삭제 상태면 false다. */
    public boolean hide() {
        if (visibility != OtherOpinionVisibility.PUBLIC) {
            return false;
        }
        visibility = OtherOpinionVisibility.HIDDEN;
        return true;
    }
}
