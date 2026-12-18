package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.*;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.*;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class VoteEligibility {
    private final PollQuery pollQuery;
    private final VoteRepository voteRepository;
    private final Clock clock;

    record Target(VotePoll poll, Instant checkedAt) {}

    // 투표와 패스는 같은 사연 행을 잠근 뒤 마감·작성자·기존 투표를 검사한다.
    Target lockEligible(String slug, Long memberId, long deviceId) {
        VotePoll poll = pollQuery.getPublicPollForVoteSubmission(slug);
        Instant now = clock.instant();
        validateEligibility(poll.summary(), memberId, deviceId, now);
        return new Target(poll, now);
    }

    private void validateEligibility(PollSummary poll, Long memberId, long deviceId, Instant now) {
        if (!now.isBefore(poll.expiresAt())) {
            throw new BusinessException(VOTE_POLL_CLOSED);
        }

        boolean authorAccount = memberId != null && memberId.equals(poll.authorId());
        boolean authorDevice = Objects.equals(poll.authorDeviceId(), deviceId);
        if (authorAccount || authorDevice) {
            throw new BusinessException(VOTE_OWN_POLL);
        }

        if (voteRepository.existsByPollIdAndDeviceId(poll.id(), deviceId)) {
            throw new BusinessException(VOTE_ALREADY_EXISTS);
        }

        if (memberId != null && voteRepository.existsByPollIdAndMemberId(poll.id(), memberId)) {
            throw new BusinessException(VOTE_ALREADY_EXISTS);
        }
    }
}
