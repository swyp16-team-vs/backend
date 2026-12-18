package com.swyp.vs.vote.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Embeddable
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VoteReasonOptionId implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "vote_id", nullable = false)
    private Long voteId;

    @Column(name = "reason_option_id", nullable = false)
    private Long reasonOptionId; // db 내부 숫자.

    public VoteReasonOptionId(long voteId, long reasonOptionId) {
        this.voteId = voteId;
        this.reasonOptionId = reasonOptionId;
    }
}
