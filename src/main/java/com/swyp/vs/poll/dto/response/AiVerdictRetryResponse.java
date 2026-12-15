package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;

public record AiVerdictRetryResponse(String slug, AiVerdictStatus aiVerdictStatus, int remainingRetries) {

    public static AiVerdictRetryResponse from(String slug, AiVerdict verdict) {
        return new AiVerdictRetryResponse(slug, verdict.getStatus(), verdict.remainingRetries());
    }
}
