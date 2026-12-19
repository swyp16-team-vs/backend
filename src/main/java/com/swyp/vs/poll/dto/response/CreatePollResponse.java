package com.swyp.vs.poll.dto.response;

import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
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

    /** @param unlockedBadges 해금된 뱃지. 뱃지 기능 전까지 항상 빈 배열이다. */
    public record RewardResponse(int earnedPoints, boolean levelUp, List<UnlockedBadge> unlockedBadges) {

        public static RewardResponse of(int earnedPoints, boolean levelUp) {
            return new RewardResponse(earnedPoints, levelUp, List.of());
        }
    }

    public record UnlockedBadge(String code, String name) {}
}
