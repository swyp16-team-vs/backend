package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.reward.UnlockedBadge;
import java.time.Instant;
import java.util.List;

/** 사연 id는 넣지 않는다. 멱등 재전송이면 reward는 null이다. */
public record CreatePollResponse(
        String slug,
        String title,
        Category category,
        JudgeType judgeType,
        String optionA,
        String optionB,
        String body,
        Instant expiresAt,
        AiVerdictStatus aiVerdictStatus,
        boolean privacyWarning,
        RewardResponse reward) {

    public static CreatePollResponse from(
            Poll poll, AiVerdictStatus aiVerdictStatus, boolean privacyWarning, RewardResponse reward) {
        return new CreatePollResponse(
                poll.getSlug(),
                poll.getTitle(),
                poll.getCategory(),
                poll.getJudgeType(),
                poll.getOptionA(),
                poll.getOptionB(),
                poll.getBody(),
                poll.getExpiresAt(),
                aiVerdictStatus,
                privacyWarning,
                reward);
    }

    /** @param unlockedBadges 이번 등록으로 해금된 뱃지. 없으면 빈 배열이다. */
    public record RewardResponse(int earnedPoints, boolean levelUp, List<UnlockedBadge> unlockedBadges) {

        public RewardResponse {
            unlockedBadges = List.copyOf(unlockedBadges);
        }
    }
}
