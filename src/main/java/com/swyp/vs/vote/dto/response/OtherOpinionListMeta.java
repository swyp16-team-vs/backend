package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

public record OtherOpinionListMeta(
        @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {}
