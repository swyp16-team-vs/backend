package com.swyp.vs.vote.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param window 익명 첫 판결 뒤 이 시간 안(경계 포함)에 로그인을 마치면 계정에 연결한다 */
@Validated
@ConfigurationProperties(prefix = "vote.first-vote-link")
public record FirstVoteLinkProperties(@NotNull Duration window) {}
