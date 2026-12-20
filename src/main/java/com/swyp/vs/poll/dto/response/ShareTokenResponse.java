package com.swyp.vs.poll.dto.response;

import com.swyp.vs.reward.UnlockedBadge;
import java.util.List;

/** @param unlockedBadges 이번 요청으로 해금된 뱃지. 없거나 비로그인이면 빈 배열 */
public record ShareTokenResponse(String token, List<UnlockedBadge> unlockedBadges) {

    public ShareTokenResponse {
        unlockedBadges = List.copyOf(unlockedBadges);
    }

    public static ShareTokenResponse withoutBadges(String token) {
        return new ShareTokenResponse(token, List.of());
    }
}
