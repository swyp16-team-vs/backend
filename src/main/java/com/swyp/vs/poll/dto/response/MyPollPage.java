package com.swyp.vs.poll.dto.response;

import java.util.List;

public record MyPollPage(List<MyPollCardResponse> items, MyPollListMeta meta) {}
