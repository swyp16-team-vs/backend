package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_OTHER_OPINION_REJECTED;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.ModerationQuery;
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
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VoteSubmissionService {

    private final PollQuery pollQuery;
    private final ShareLinkQuery shareLinkQuery;
    private final VoteSelectionValidator selectionValidator;
    private final VoteRepository voteRepository;
    private final VoteReasonOptionRepository voteReasonOptionRepository;
    private final OtherOpinionRepository otherOpinionRepository;
    private final VoteResultReader voteResultReader;
    private final VoteEligibility eligibility;
    private final ModerationQuery moderation;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public VoteResultResponse submit(
            String slug, AuthenticatedMember member, long deviceId, SubmitVoteRequest request) {
        Long memberId = member == null ? null : member.memberId();

        // AI를 부르지 않는 로컬 욕설 사전 검사라 트랜잭션 안에서 하되, 사연 행을 잠그기 전에 해 다른 투표와 수정이 기다리지 않게 한다.
        if (request.otherOpinion() != null && moderation.containsProfanity(request.otherOpinion())) {
            throw new BusinessException(VOTE_OTHER_OPINION_REJECTED);
        }

        var target = eligibility.lockEligible(slug, memberId, deviceId);
        VotePoll votePoll = target.poll();
        PollSummary poll = votePoll.summary();
        Instant now = target.checkedAt();

        List<ReasonOptionSummary> pollReasons = pollQuery.findReasonOptions(poll.id());
        var selection = selectionValidator.validate(poll.judgeType(), request, pollReasons);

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
}
