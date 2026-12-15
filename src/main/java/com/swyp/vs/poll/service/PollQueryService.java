package com.swyp.vs.poll.service;

import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.repository.PollRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollQueryService implements PollQuery {

    private final PollRepository pollRepository;

    @Override
    public Optional<PollSummary> findBySlug(String slug) {
        return pollRepository.findBySlug(slug).map(PollQueryService::toSummary);
    }

    private static PollSummary toSummary(Poll poll) {
        return new PollSummary(
                poll.getId(),
                poll.getAuthorId(),
                poll.getAuthorDeviceId(),
                poll.getJudgeType().name(),
                poll.getVisibility().name(),
                poll.getExpiresAt());
    }

    @Override
    public int countPublicPollsByAuthorId(long memberId) {
        return Math.toIntExact(pollRepository.countPublicPollsByAuthorId(memberId));
    }
}
