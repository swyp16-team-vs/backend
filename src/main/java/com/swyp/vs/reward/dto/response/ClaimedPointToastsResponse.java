package com.swyp.vs.reward.dto.response;

import java.util.List;

/** 이번 요청에서 수령한 적립 토스트. 근거 이벤트(행동 한 번)마다 토스트 하나이며, 없으면 빈 배열이다. */
public record ClaimedPointToastsResponse(List<Toast> toasts) {

    public record Toast(int totalPoints, List<Item> items) {}

    public record Item(String actionType, int points) {}
}
