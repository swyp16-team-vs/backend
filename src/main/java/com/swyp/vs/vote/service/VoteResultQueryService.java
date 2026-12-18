package com.swyp.vs.vote.service;

import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.vote.domain.Vote;
import com.swyp.vs.vote.dto.response.MyVoteResponse;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.repository.VoteReasonOptionRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VoteResultQueryService {

    private final VoteResultAccessService accessService;
    private final PollQuery pollQuery;
    private final VoteReasonOptionRepository voteReasonOptionRepository;
    private final VoteResultReader voteResultReader;

    /**
     * 한 요청에서 내 투표, 이유, 전체 집계를 여러 번 조회하므로
     * 같은 트랜잭션의 일관된 스냅샷을 사용한다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VoteResultResponse getResult(String slug, Long memberId, long deviceId) {

        var access = accessService.getAccess(slug, memberId, deviceId);
        long pollId = access.poll().summary().id();

        List<ReasonOptionSummary> pollReasons = pollQuery.findReasonOptions(pollId);

        // 작성자 또는 마감 후 방문자가 투표하지 않았다면 JSON의 myVote는 null이다.
        // 투표는 했지만 이유를 고르지 않았다면 myVote는 존재하고 selectedReasons만 빈 배열이다.
        MyVoteResponse myVote =
                access.myVote().map(vote -> toMyVoteResponse(vote, pollReasons)).orElse(null);

        // 투표 제출 API가 사용하는 기존 Reader에 응답 조립을 맡긴다.
        return voteResultReader.read(access.poll(), pollReasons, myVote, access.checkedAt());
    }

    private MyVoteResponse toMyVoteResponse(Vote vote, List<ReasonOptionSummary> pollReasons) {

        Set<Long> selectedIds = voteReasonOptionRepository.findSelectedReasonOptionIds(vote.getId());

        // 화면 표시 순서로 조회된 전체 선택지에서 내가 고른 항목만 남긴다.
        List<ReasonOptionSummary> selectedReasons = pollReasons.stream()
                .filter(reason -> selectedIds.contains(reason.id()))
                .toList();

        // 기존 DTO가 decisionValue를 A/B/NEUTRAL로 변환한다.
        // 응답에 담기는 이유 식별자는 내부 ID가 아니라 각 선택지의 publicId다.
        return MyVoteResponse.from(vote.getDecisionValue(), selectedReasons);
    }
}
