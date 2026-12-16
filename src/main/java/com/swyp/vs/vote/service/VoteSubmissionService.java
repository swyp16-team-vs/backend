package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_ALREADY_EXISTS;
import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_OWN_POLL;
import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_POLL_CLOSED;
import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_VOTER_KEY_REQUIRED;

import com.swyp.vs.auth.VisitorQuery;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.ShareLinkQuery;
import com.swyp.vs.vote.domain.OtherOpinion;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.domain.VoteReasonOption;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.dto.response.MyVoteResponse;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import com.swyp.vs.vote.repository.VoteReasonOptionRepository;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VoteSubmissionService {

    private final VisitorQuery visitorQuery;
    private final PollQuery pollQuery;
    private final ShareLinkQuery shareLinkQuery;
    private final VoteSelectionValidator selectionValidator;
    private final VoteRepository voteRepository;
    private final VoteReasonOptionRepository voteReasonOptionRepository;
    private final OtherOpinionRepository otherOpinionRepository;
    private final VoteResultReader voteResultReader;
    private final Clock clock;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public VoteResultResponse submit(
            String slug, AuthenticatedMember member, String visitorId, SubmitVoteRequest request) {
        long deviceId =
                visitorQuery.findDeviceId(visitorId).orElseThrow(() -> new BusinessException(VOTE_VOTER_KEY_REQUIRED));
        Long memberId = member == null ? null : member.memberId();

        VotePoll votePoll = pollQuery.getPublicPollForVoteSubmission(slug);
        PollSummary poll = votePoll.summary();

        // 잠금을 기다리는 사이 마감될 수 있으므로, 잠금을 얻은 뒤 시각을 읽는다.
        Instant now = clock.instant();
        validateEligibility(poll, memberId, deviceId, now);

        List<ReasonOptionSummary> pollReasons = pollQuery.findReasonOptions(poll.id());
        var selection = selectionValidator.validate(poll.judgeType(), request, pollReasons);

        /**
         * 기타 의견이 있으면 욕설, 혐오 표현 검사가 이루어진다.
         * 이 부분에 추가해야한다.
         */
        Long shareLinkId = shareLinkQuery
                .findAttribution(poll.id(), request.ref())
                .map(ShareLinkQuery.Attribution::shareLinkId)
                .orElse(null);

        Vote vote = voteRepository.save(Vote.create(
                memberId,
                deviceId,
                poll.id(),
                shareLinkId,
                request.fullRead(),
                selection.decisionValue(),
                request.inputMethod(),
                now));

        List<VoteReasonOption> selectedOptions = selection.selectedReasons().stream()
                .map(reason -> VoteReasonOption.create(vote.getId(), reason.id(), poll.id()))
                .toList();
        voteReasonOptionRepository.saveAll(selectedOptions);

        if (request.otherOpinion() != null) {
            otherOpinionRepository.save(
                    OtherOpinion.create(vote.getId(), memberId, deviceId, request.otherOpinion(), now));
        }

        // 같은 영속성 컨텍스트의 투표·이유·의견을 집계 쿼리 전에 DB에 반영한다.
        // -> 결과 조회에 방금 저장한 투표, 선택한 이유, 기타 의견이 포함된다.
        // flush 이후에도 트랜잭션은 유지되므로, 뒤에서 실패하면 함께 롤백된다.
        voteRepository.flush();

        MyVoteResponse myVote = MyVoteResponse.from(selection.decisionValue(), selection.selectedReasons());

        return voteResultReader.read(votePoll, pollReasons, myVote, now);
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
