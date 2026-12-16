package com.swyp.vs.vote.service;

import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.vote.dto.response.AiResultResponse;
import com.swyp.vs.vote.dto.response.HumanResultResponse;
import com.swyp.vs.vote.dto.response.MyVoteResponse;
import com.swyp.vs.vote.dto.response.OtherOpinionResponse;
import com.swyp.vs.vote.dto.response.ReasonResultResponse;
import com.swyp.vs.vote.dto.response.VotePollResponse;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import com.swyp.vs.vote.repository.VoteReasonOptionRepository;
import com.swyp.vs.vote.repository.VoteRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VoteResultReader {
    /**투표 저장 이후 사람 판결, 이유 집계, 최신 기타 의견, AI 판결을 읽어 VoteResultResponse 를 완성한다.**/
    private final VoteRepository voteRepository;

    private final VoteReasonOptionRepository voteReasonOptionRepository;
    private final OtherOpinionRepository otherOpinionRepository;
    private final PollQuery pollQuery;

    public VoteResultResponse read(
            VotePoll poll, List<ReasonOptionSummary> pollReasons, MyVoteResponse myVote, Instant now) {
        long pollId = poll.summary().id();
        String judgeType = poll.summary().judgeType();

        long[] countsByScore = new long[11];
        for (var row : voteRepository.countVotesByDecisionValue(pollId)) {
            countsByScore[row.getDecisionValue()] = row.getVoteCount();
        }

        Map<Long, Long> countByOptionId = new HashMap<>();
        for (var row : voteReasonOptionRepository.countSelectionsByReasonOption(pollId)) {
            countByOptionId.put(row.getReasonOptionId(), row.getSelectedCount());
        }

        List<OtherOpinionResponse> otherOpinions = otherOpinionRepository.findLatestPublicOpinions(pollId).stream()
                .map(OtherOpinionResponse::from)
                .toList();

        AiResultResponse aiResult = pollQuery
                .findReadyAiVerdict(pollId)
                .map(verdict -> AiResultResponse.from(judgeType, verdict.decisionValue(), verdict.body()))
                .orElse(null);

        return new VoteResultResponse(
                VotePollResponse.from(poll, now),
                Arrays.stream(countsByScore).sum(),
                HumanResultResponse.from(judgeType, countsByScore),
                myVote,
                voteReasonOptionRepository.countVotesWithReasons(pollId),
                ReasonResultResponse.from(judgeType, pollReasons, countByOptionId),
                otherOpinionRepository.countPublicOpinions(pollId),
                otherOpinions,
                aiResult);
    }
}
