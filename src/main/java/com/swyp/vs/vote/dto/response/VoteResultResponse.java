package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

// response dto 들을 하나에 담는다.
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
