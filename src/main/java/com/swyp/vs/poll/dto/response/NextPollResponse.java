package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.Poll;

public record NextPollResponse(String slug) {

    public static NextPollResponse from(Poll poll) {
        return new NextPollResponse(poll.getSlug());
    }
}
