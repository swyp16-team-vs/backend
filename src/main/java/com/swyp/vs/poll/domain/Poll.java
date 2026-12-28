package com.swyp.vs.poll.domain;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.id.RandomIds;
import com.swyp.vs.poll.exception.PollErrorCode;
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

    @Column(name = "last_juror_number", nullable = false)
    private long lastJurorNumber;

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

    /**
     * 수정할 수 있는 상태인지 확인한다. 글쓴이와 삭제 여부는 호출하는 쪽이 먼저 확인한다.
     *
     * @param hasVotes 패스를 뺀 투표가 한 건이라도 있는지
     */
    public void requireEditable(boolean hasVotes, Instant now) {
        if (hasVotes) {
            throw new BusinessException(PollErrorCode.POLL_HAS_VOTES);
        }
        if (isClosed(now)) {
            throw new BusinessException(PollErrorCode.POLL_ALREADY_CLOSED);
        }
        if (visibility != Visibility.PUBLIC) {
            throw new BusinessException(PollErrorCode.POLL_NOT_EDITABLE);
        }
    }

    /** 내용(제목, 판결 방식, 선택지, 설명)이 바뀌는지. 공백과 줄바꿈만 다르면 바뀌지 않은 것으로 본다. */
    public boolean changesContent(PollEdit edit) {
        return changes(title, edit.title())
                || (edit.judgeType() != null && edit.judgeType() != judgeType)
                || changes(optionA, edit.optionA())
                || changes(optionB, edit.optionB())
                || changes(body, edit.body());
    }

    /**
     * 보낸 항목만 고친다. 값을 모두 검증한 뒤에 바꾼다. 내용이 바뀌면 revision을 올린다.
     * 기한은 최초 등록 시각 기준으로 다시 계산하며, 이미 지난 기한이면 거절한다.
     *
     * @return 내용이 바뀌었는지. 바뀌었으면 이유 선택지와 AI 판결을 새로 만들어야 한다.
     */
    public boolean edit(PollEdit edit, Instant now) {
        String newTitle = edit.title() == null ? title : TextLength.require(edit.title(), 2, 100);
        String newOptionA = edit.optionA() == null ? optionA : TextLength.require(edit.optionA(), 1, 100);
        String newOptionB = edit.optionB() == null ? optionB : TextLength.require(edit.optionB(), 1, 100);
        String newBody = edit.body() == null ? body : TextLength.require(edit.body(), 0, 3000);
        Instant newExpiresAt = expiresAt;
        if (edit.duration() != null) {
            newExpiresAt = createdAt.plus(edit.duration().getDuration());
            if (!newExpiresAt.isAfter(now)) {
                throw new BusinessException(PollErrorCode.POLL_DURATION_ALREADY_PASSED);
            }
        }

        boolean contentChanged = changesContent(edit);
        if (edit.category() != null) {
            category = edit.category();
        }
        expiresAt = newExpiresAt;
        if (contentChanged) {
            title = changes(title, newTitle) ? newTitle : title;
            optionA = changes(optionA, newOptionA) ? newOptionA : optionA;
            optionB = changes(optionB, newOptionB) ? newOptionB : optionB;
            body = changes(body, newBody) ? newBody : body;
            judgeType = edit.judgeType() == null ? judgeType : edit.judgeType();
            revision++;
        }
        return contentChanged;
    }

    private static boolean changes(String current, String requested) {
        return requested != null && !PollText.same(current, requested);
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

    /** 신고나 운영 조치로 숨긴다. 공개 상태가 아니면 아무것도 바꾸지 않고 false를 돌려준다. */
    public boolean hide() {
        if (visibility != Visibility.PUBLIC) {
            return false;
        }
        visibility = Visibility.HIDDEN;
        return true;
    }

    public long issueJurorNumber() {
        return ++lastJurorNumber;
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
