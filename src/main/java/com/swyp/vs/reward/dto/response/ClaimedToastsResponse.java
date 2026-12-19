package com.swyp.vs.reward.dto.response;

import com.swyp.vs.reward.UnlockedBadge;
import java.util.List;

/** 이번 요청에서 수령한 토스트만 담는다. 없으면 빈 배열이다. */
public record ClaimedToastsResponse(List<UnlockedBadge> badges) {}
