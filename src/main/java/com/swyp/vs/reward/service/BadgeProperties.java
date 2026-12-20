package com.swyp.vs.reward.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 뱃지 판정 수치. CONVENTIONS에 따라 설정값으로 관리한다.
 *
 * @param dawnEndHour 새벽 판사는 KST 0시부터 이 시각 전까지의 판결을 센다
 */
@Validated
@ConfigurationProperties(prefix = "reward.badges")
public record BadgeProperties(
        @Positive int votes,
        @Positive int veteranVotes,
        @Positive int reasons,
        @Positive int fullReads,
        @Positive int opinions,
        @Positive int categoryVotes,
        @Positive int categories,
        @Positive int dawnVotes,
        @Positive @Max(24) int dawnEndHour,
        @Positive int popularPollVotes,
        @Positive int polls,
        @Positive int majorityVotes,
        @Positive int minorityVotes,
        @Positive int tieVotes,
        @Positive int aiAgreeVotes,
        @Positive int aiDisagreeVotes,
        @Positive int shareInflowVotes) {}
