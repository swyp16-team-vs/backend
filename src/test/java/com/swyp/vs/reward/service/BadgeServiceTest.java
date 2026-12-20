package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.dto.response.MyBadgesResponse.BadgeItem;
import com.swyp.vs.reward.service.PointFixture.Member;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 뱃지 목록, 확인, 토스트. 테스트마다 새 회원을 써서 서로 격리한다. */
@Import({TestcontainersConfiguration.class, MutableClockConfig.class})
@SpringBootTest
class BadgeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");
    private static final int THREADS = 8;

    @Autowired
    BadgeService badges;

    @Autowired
    JdbcTemplate db;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MemberQuery members;

    @Autowired
    PollRepository polls;

    @Autowired
    ReasonOptionRepository reasons;

    @Autowired
    AiVerdictRepository verdicts;

    Member member;

    @BeforeEach
    void setUp() {
        member = new PointFixture(db, tx, members, polls, reasons, verdicts).member(true, NOW);
    }

    private void earn(long... badgeIds) {
        for (long badgeId : badgeIds) {
            db.update(
                    "INSERT INTO member_badge (member_id, badge_id, earned_at) VALUES (?, ?, ?)",
                    member.id(),
                    badgeId,
                    LocalDateTime.ofInstant(NOW.plusSeconds(badgeId), ZoneOffset.UTC));
        }
    }

    @Test
    void 목록은_26종을_id_순으로_주고_잠금_뱃지는_이름과_설명_없이_힌트만_준다() {
        earn(1, 5);

        var response = badges.getMyBadges(member.id());

        assertThat(response.totalCount()).isEqualTo(26);
        assertThat(response.earnedCount()).isEqualTo(2);
        assertThat(response.unseenCount()).isEqualTo(2);
        assertThat(response.badges()).extracting(BadgeItem::badgeId).startsWith(1L, 2L, 3L);
        BadgeItem earned = response.badges().getFirst();
        assertThat(earned.status()).isEqualTo("EARNED");
        assertThat(earned.name()).isEqualTo("첫 판결");
        assertThat(earned.description()).isNotBlank();
        assertThat(earned.hint()).isNull();
        BadgeItem locked = response.badges().get(1);
        assertThat(locked.status()).isEqualTo("LOCKED");
        assertThat(locked.isEarned()).isFalse();
        assertThat(locked.name()).isNull();
        assertThat(locked.description()).isNull();
        assertThat(locked.hint()).isEqualTo("이번엔 내가 물어볼 차례");
    }

    @Test
    void 확인_처리하면_미확인_개수가_0이고_이후_새로_얻은_뱃지는_미확인으로_시작한다() {
        earn(1);

        badges.markAllSeen(member.id());
        assertThat(badges.getMyBadges(member.id()).unseenCount()).isZero();

        earn(2);
        assertThat(badges.getMyBadges(member.id()).unseenCount()).isEqualTo(1);
    }

    @Test
    void 토스트는_한_번만_수령하고_확인_상태는_바꾸지_않는다() {
        earn(1, 2);

        var first = badges.claimToasts(member.id());
        var second = badges.claimToasts(member.id());

        assertThat(first.badges()).containsExactly(new UnlockedBadge(1, "첫 판결"), new UnlockedBadge(2, "첫 사연"));
        assertThat(second.badges()).isEmpty();
        assertThat(badges.getMyBadges(member.id()).unseenCount()).isEqualTo(2);
    }

    @Test
    void 토스트를_동시에_수령해도_뱃지는_한_요청에만_돌려준다() throws Exception {
        earn(1, 2, 3);
        var ready = new CountDownLatch(THREADS);
        var start = new CountDownLatch(1);
        List<UnlockedBadge> claimed = new ArrayList<>();

        try (var pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<List<UnlockedBadge>>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return badges.claimToasts(member.id()).badges();
                }));
            }
            assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<List<UnlockedBadge>> future : futures) {
                claimed.addAll(future.get(60, TimeUnit.SECONDS));
            }
        }

        assertThat(claimed).extracting(UnlockedBadge::badgeId).containsExactlyInAnyOrder(1L, 2L, 3L);
    }
}
