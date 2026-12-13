package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.Poll;
import java.time.Instant;

public record PollPreviewResponse(
        String slug,
        String title,
        Category category,
        String optionA,
        String optionB,
        String body,
        Instant expiresAt,
        boolean closed) {

    public static PollPreviewResponse from(Poll poll, boolean closed) {
        return new PollPreviewResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getOptionA(),
                poll.getOptionB(),
                poll.getBody(),
                poll.getExpiresAt(),
                closed);
    }
}
