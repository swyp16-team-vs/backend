package com.swyp.vs.vote.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "vote_reason_option")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VoteReasonOption {

    @EmbeddedId // 복합키(vote_id, reason_option_id)에 매핑
    private VoteReasonOptionId id;

    @Column(name = "poll_id", nullable = false)
    private Long pollId;

    public static VoteReasonOption create(long voteId, long reasonOptionId, long pollId) {
        VoteReasonOption selection = new VoteReasonOption();
        selection.id = new VoteReasonOptionId(voteId, reasonOptionId);
        selection.pollId = pollId;
        return selection;
    }
}
