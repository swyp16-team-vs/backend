package com.swyp.vs.poll.dto.response;

import java.util.List;

public record PollPage(List<PollCardResponse> items, PollListMeta meta) {}
