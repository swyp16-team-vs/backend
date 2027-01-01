package com.swyp.vs.auth.service;

import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 만료된 로그인 시도와 refresh token을 지운다. 만료된 토큰은 이미 무효로 처리하므로 지워도 재사용 탐지가 달라지지 않는다.
 * 대상 id를 잠금 없이 읽고 기본 키로 나눠 지워, 로그인과 토큰 회전이 기다리지 않게 한다.
 */
@Component
@RequiredArgsConstructor
public class ExpiredAuthDataPurger {

    static final int BATCH_SIZE = 500;

    /** 만료 직전에 시작한 콜백이 카카오 응답을 기다리는 동안 행이 사라지지 않게 두는 여유. */
    private static final Duration GRACE = Duration.ofHours(1);

    private final OauthLoginAttemptRepository attempts;
    private final RefreshTokenRepository refreshTokens;
    private final TransactionTemplate transaction;
    private final Clock clock;

    @Scheduled(
            fixedDelayString = "${vs.purge.expired-auth-delay:PT1H}",
            initialDelayString = "${vs.purge.initial-delay:PT5M}")
    public void purge() {
        Instant cutoff = clock.instant().minus(GRACE);
        Limit limit = Limit.of(BATCH_SIZE);
        purgeInBatches(
                () -> attempts.findExpiredStateHashes(cutoff, limit), ids -> attempts.deleteExpired(ids, cutoff));
        purgeInBatches(() -> refreshTokens.findExpiredIds(cutoff, limit), refreshTokens::deleteByIds);
    }

    private <T> void purgeInBatches(Supplier<List<T>> find, Consumer<List<T>> delete) {
        List<T> ids;
        do {
            ids = find.get();
            if (!ids.isEmpty()) {
                List<T> batch = ids;
                transaction.executeWithoutResult(status -> delete.accept(batch));
            }
        } while (ids.size() == BATCH_SIZE);
    }
}
