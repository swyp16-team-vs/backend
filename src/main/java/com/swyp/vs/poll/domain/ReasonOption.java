package com.swyp.vs.poll.domain;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.id.RandomIds;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReasonOption {

    /** 서버가 쪽마다 붙이는 "기타" 선택지 문구. */
    public static final String OTHER_BODY = "기타: 자유로운 의견";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 22, nullable = false, updatable = false)
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poll_id", nullable = false, updatable = false)
    private Poll poll;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10, nullable = false)
    private Side side;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String body;

    @Column(name = "is_edited", nullable = false)
    private boolean edited;

    @Column(nullable = false)
    private int displayOrder;

    public static ReasonOption create(Poll poll, Side side, String body, boolean edited, int displayOrder) {
        if ((side == Side.COMMON) != (poll.getJudgeType() == JudgeType.SCALE)) {
            throw new BusinessException(CommonErrorCode.COMMON_VALIDATION_FAILED);
        }
        ReasonOption option = new ReasonOption();
        option.publicId = RandomIds.generate();
        option.poll = poll;
        option.side = side;
        option.body = TextLength.require(body, 1, 100);
        option.edited = edited;
        option.displayOrder = displayOrder;
        return option;
    }
}
