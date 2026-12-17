package com.swyp.vs.poll.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** ERD에 updated_at이 없어 BaseEntity를 상속하지 않는다. */
@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Poll {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long authorId;

    private Long authorDeviceId;

    @Column(length = 96, nullable = false, updatable = false)
    private String slug;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 40, nullable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    private JudgeType judgeType;

    @Column(name = "option_a", nullable = false)
    private String optionA;

    @Column(name = "option_b", nullable = false)
    private String optionB;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16, nullable = false)
    private Visibility visibility;

    @Column(nullable = false)
    private int revision;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant finalizedAt;

    private Instant deletedAt;

    public static Poll create(
            Long authorId,
            Long authorDeviceId,
            String title,
            Category category,
            JudgeType judgeType,
            String optionA,
            String optionB,
            String body,
            PollDuration duration,
            Instant now) {
        Poll poll = new Poll();
        poll.authorId = authorId;
        poll.authorDeviceId = authorDeviceId;
        poll.slug = RandomIds.generate();
        poll.title = TextLength.require(title, 2, 100);
        poll.category = Objects.requireNonNull(category);
        poll.judgeType = Objects.requireNonNull(judgeType);
        poll.optionA = TextLength.require(optionA, 1, 100);
        poll.optionB = TextLength.require(optionB, 1, 100);
        poll.body = TextLength.require(Objects.requireNonNullElse(body, ""), 0, 3000);
        poll.visibility = Visibility.PUBLIC;
        poll.revision = 1;
        poll.createdAt = now;
        poll.expiresAt = now.plus(duration.getDuration());
        return poll;
    }

    /** 소프트 삭제한다. 이미 삭제됐으면 아무것도 바꾸지 않고 false를 돌려준다. */
    public boolean delete(Instant now) {
        if (isDeleted()) {
            return false;
        }
        visibility = Visibility.DELETED;
        deletedAt = Objects.requireNonNull(now);
        return true;
    }

    public boolean isDeleted() {
        return visibility == Visibility.DELETED || deletedAt != null;
    }

    public boolean isClosed(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean isAuthoredBy(Long memberId, Long deviceId) {
        return (memberId != null && memberId.equals(authorId)) || (deviceId != null && deviceId.equals(authorDeviceId));
    }
}
