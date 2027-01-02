package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollQueryService implements PollQuery {

    private final PollRepository pollRepository;
    private final ReasonOptionRepository reasonOptionRepository;
    private final AiVerdictRepository aiVerdictRepository;

    @Override
    public Optional<PollSummary> findBySlug(String slug) {
        return pollRepository.findBySlug(slug).map(PollQueryService::toSummary);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<PollSummary> findBySlugForUpdate(String slug) {
        return pollRepository.findBySlugForUpdate(slug).map(PollQueryService::toSummary);
    }

    @Override
    public List<ReasonOptionSummary> findReasonOptions(long pollId) {
        return reasonOptionRepository.findByPollIdOrderBySideAscDisplayOrderAsc(pollId).stream()
                .map(option -> new ReasonOptionSummary(
                        option.getId(), option.getPublicId(), option.getSide().name(), option.getBody()))
                .toList();
    }

    // AI 판결 조회하기
    @Override
    public Optional<AiVerdictSummary> findReadyAiVerdict(long pollId) {
        return aiVerdictRepository
                .findReadyForCurrentRevision(pollId)
                .map(verdict -> new AiVerdictSummary(verdict.getDecisionValue(), verdict.getBody()));
    }

    // 투표 제출에 들어가는 poll 정보
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<VotePoll> findForVoteSubmission(String slug) {
        return pollRepository.findBySlugForUpdate(slug).map(PollQueryService::toVotePoll);
    }

    @Override
    public VotePoll getPublicPollForVoteResult(String slug) {
        return pollRepository
                .findBySlug(slug)
                .filter(poll -> poll.getVisibility() == Visibility.PUBLIC && !poll.isDeleted())
                .map(PollQueryService::toVotePoll)
                .orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
    }

    @Override
    public List<Long> findFinalizationCandidates(Instant cutoff, int limit) {
        return pollRepository.findFinalizationCandidates(cutoff, Limit.of(limit));
    }

    @Override
    public List<Long> findExpiredIds(Collection<Long> pollIds, Instant cutoff) {
        return pollRepository.findExpiredIds(pollIds, cutoff);
    }

    @Override
    public Optional<FinalizationTarget> findFinalizationTarget(long pollId) {
        return pollRepository
                .findById(pollId)
                .map(poll -> new FinalizationTarget(
                        poll.getId(),
                        poll.getVisibility() == Visibility.PUBLIC,
                        poll.getCategory().name(),
                        poll.getFinalizedAt() != null,
                        findReadyAiVerdict(pollId)
                                .map(AiVerdictSummary::decisionValue)
                                .orElse(null),
                        poll.getAuthorId()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int markFinalized(long pollId, Instant now) {
        return pollRepository.markFinalized(pollId, now);
    }

    private static VotePoll toVotePoll(Poll poll) {
        return new VotePoll(
                toSummary(poll),
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory().name(),
                poll.getOptionA(),
                poll.getOptionB());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long issueJurorNumberForLockedPoll(long pollId) {
        Poll poll = pollRepository.getReferenceById(pollId);
        return poll.issueJurorNumber();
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
}
