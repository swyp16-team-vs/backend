package com.swyp.vs.vote.service;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_OTHER_OPINION_REJECTED;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.activity.ServerEventLog.VoteCast;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.ShareLinkQuery;
import com.swyp.vs.poll.ShareLinkQuery.Attribution;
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
import org.springframework.context.ApplicationEventPublisher;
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
    private final MemberQuery members;
    private final VotePointAccrual pointAccrual;
    private final ServerEventLog serverEvents;
    private final ApplicationEventPublisher events;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public VoteResultResponse submit(
            String slug, AuthenticatedMember member, long deviceId, SubmitVoteRequest request) {
        Long memberId = member == null ? null : member.memberId();

        // AI를 부르지 않는 로컬 욕설 사전 검사라 트랜잭션 안에서 하되, 사연 행을 잠그기 전에 해 다른 투표와 수정이 기다리지 않게 한다.
        if (request.otherOpinion() != null && moderation.containsProfanity(request.otherOpinion())) {
            throw new BusinessException(VOTE_OTHER_OPINION_REJECTED);
        }

        // 포인트 순번과 첫 판결은 회원 단위로 세므로 같은 회원의 투표를 직렬화한다. 투표 INSERT의 FK 잠금보다 먼저, 사연 잠금보다 먼저 잡아
        // 회원 → 사연 순서를 지킨다. 투표 시각도 잠금 뒤에 정해져 순번과 시각 순서가 어긋나지 않는다.
        // 글쓴이와 공유자 행은 잠그지 않는다. 사연 삭제가 사연 → 글쓴이(FK) 순으로 잠그므로, 여기서 글쓴이를 먼저 잡으면 서로 막힌다.
        if (memberId != null && !members.lockForSessionChange(memberId)) {
            throw new IllegalStateException("회원이 없습니다.");
        }

        var target = eligibility.lockEligible(slug, memberId, deviceId);
        VotePoll votePoll = target.poll();
        PollSummary poll = votePoll.summary();
        Instant now = target.checkedAt();

        List<ReasonOptionSummary> pollReasons = pollQuery.findReasonOptions(poll.id());
        var selection = selectionValidator.validate(poll.judgeType(), request, pollReasons);

        Attribution attribution =
                shareLinkQuery.findAttribution(poll.id(), request.ref()).orElse(null);
        Long shareLinkId = attribution == null ? null : attribution.shareLinkId();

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
            long jurorNumber = pollQuery.issueJurorNumberForLockedPoll(poll.id());

            otherOpinionRepository.save(OtherOpinion.create(
                    vote.getId(), poll.id(), memberId, deviceId, jurorNumber, request.otherOpinion(), now));
        }

        // 같은 영속성 컨텍스트의 투표·이유·의견을 집계 쿼리 전에 DB에 반영한다.
        // -> 결과 조회에 방금 저장한 투표, 선택한 이유, 기타 의견이 포함된다.
        // flush 이후에도 트랜잭션은 유지되므로, 뒤에서 실패하면 함께 롤백된다.
        voteRepository.flush();

        boolean shareInflow = attribution != null && !attribution.isSharer(memberId, deviceId);
        serverEvents.recordVoteCast(
                new VoteCast(
                        memberId,
                        deviceId,
                        poll.id(),
                        vote.getId(),
                        votePoll.category(),
                        request.inputMethod().name(),
                        shareInflow),
                now);

        if (memberId != null) {
            pointAccrual.accrue(vote, votePoll.category(), !selectedOptions.isEmpty(), request.otherOpinion() != null);
        }

        MyVoteResponse myVote = MyVoteResponse.from(selection.decisionValue(), selection.selectedReasons());

        VoteResultResponse result = voteResultReader.read(votePoll, pollReasons, myVote, now);
        events.publishEvent(new AuthorRewardRequested(
                vote.getId(),
                poll.id(),
                deviceId,
                now,
                poll.authorId(),
                shareInflow ? attribution.sharerMemberId() : null,
                shareInflow,
                result.totalVotes()));
        if (poll.authorId() != null) {
            events.publishEvent(new PollVoteCounted(poll.authorId(), result.totalVotes()));
        }
        return result;
    }
}
