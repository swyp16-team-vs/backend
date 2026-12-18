package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** 투표 제출과 결과 조회가 공유하는 응답. 기타 의견은 전체 개수와 최신 공개 의견 최대 3개를 담는다. */
public record VoteResultResponse(
        VotePollResponse poll,
        long totalVotes,

        @JsonInclude(JsonInclude.Include.ALWAYS) HumanResultResponse humanResult,

        @JsonInclude(JsonInclude.Include.ALWAYS) MyVoteResponse myVote,

        long reasonVoterCount,
        List<ReasonResultResponse> reasonResults,

        long otherOpinionCount,
        List<OtherOpinionResponse> otherOpinions,

        @JsonInclude(JsonInclude.Include.ALWAYS) AiResultResponse aiResult) {}
