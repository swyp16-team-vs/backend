package com.swyp.vs.reward.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.member.MemberQuery;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Import({TestcontainersConfiguration.class, AttendanceServiceTest.ClockConfig.class})
@SpringBootTest
class AttendanceServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 1);

    @Autowired
    AttendanceService attendance;

    @Autowired
    MemberQuery members;

    @Autowired
    JdbcTemplate db;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MutableClock clock;

    /** 테스트마다 다른 회원을 써서 데이터 정리 없이 서로 격리한다. */
    private long[] newMember(boolean firstBonusEligible) {
        String key = UUID.randomUUID().toString();
        db.update("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(?, 256)))", key);
        long deviceId = db.queryForObject(
                "SELECT id FROM device WHERE visitor_cookie_digest = UNHEX(SHA2(?, 256))", Long.class, key);
        long memberId = members.registerKakaoMember(
                        key,
                        deviceId,
                        Map.of(
                                MemberQuery.AgreementType.MINIMUM_AGE, "v1",
                                MemberQuery.AgreementType.TERMS, "v1",
                                MemberQuery.AgreementType.PRIVACY, "v1"),
                        clock.instant(),
                        firstBonusEligible,
                        1)
                .id();
        return new long[] {memberId, deviceId};
    }

    private void onDay(LocalDate day) {
        clock.set(day.atTime(9, 0).atZone(KST).toInstant());
    }

    private int totalPoints(long memberId) {
        return db.queryForObject(
                "SELECT COALESCE(SUM(delta), 0) FROM point WHERE member_id = ?", Integer.class, memberId);
    }

    private int pointsOf(long memberId, String action) {
        return db.queryForObject(
                "SELECT COALESCE(SUM(delta), 0) FROM point WHERE member_id = ? AND action_type = ?",
                Integer.class,
                memberId,
                action);
    }

    private int levelNumber(long memberId) {
        return db.queryForObject(
                "SELECT l.level_number FROM `member` m JOIN `level` l ON l.id = m.level_id WHERE m.id = ?",
                Integer.class,
                memberId);
    }

    @Test
    void 하루_첫_요청에_2점을_주고_같은_날_다시_요청하면_적립하지_않는다() {
        onDay(DAY_1);
        long[] member = newMember(true);

        attendance.attendToday(member[0], member[1]);
        attendance.attendToday(member[0], member[1]);

        assertThat(totalPoints(member[0])).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM attendance WHERE member_id = ?", Integer.class, member[0]))
                .isEqualTo(1);
    }

    @Test
    void 가입일_출석은_첫_출석_보너스를_더해_32점이다() {
        onDay(DAY_1);
        long[] member = newMember(true);

        tx.executeWithoutResult(status -> attendance.attendOnSignup(member[0], member[1], true));
        attendance.attendToday(member[0], member[1]);

        assertThat(totalPoints(member[0])).isEqualTo(32);
        assertThat(pointsOf(member[0], "FIRST_ATTENDANCE")).isEqualTo(30);
    }

    @Test
    void 재가입_제한_회원의_가입일_출석은_2점만_준다() {
        onDay(DAY_1);
        long[] member = newMember(false);

        tx.executeWithoutResult(status -> attendance.attendOnSignup(member[0], member[1], false));

        assertThat(totalPoints(member[0])).isEqualTo(2);
    }

    @Test
    void 연속_7일째에만_15점을_주고_14일째에는_주지_않는다() {
        long[] member = newMember(true);

        for (int day = 0; day < 14; day++) {
            onDay(DAY_1.plusDays(day));
            attendance.attendToday(member[0], member[1]);
        }

        assertThat(pointsOf(member[0], "ATTENDANCE_STREAK_7")).isEqualTo(15);
        assertThat(totalPoints(member[0])).isEqualTo(14 * 2 + 15);
    }

    @Test
    void 연속이_끊긴_뒤_새로_7일을_채우면_다시_15점을_준다() {
        long[] member = newMember(true);

        for (int day = 0; day < 7; day++) {
            onDay(DAY_1.plusDays(day));
            attendance.attendToday(member[0], member[1]);
        }
        // 8일째 결석 후 9일째부터 다시 7일
        for (int day = 8; day < 15; day++) {
            onDay(DAY_1.plusDays(day));
            attendance.attendToday(member[0], member[1]);
        }

        assertThat(pointsOf(member[0], "ATTENDANCE_STREAK_7")).isEqualTo(30);
    }

    @Test
    void 같은_날_동시_요청이_와도_출석과_적립은_한_번만_반영된다() throws Exception {
        onDay(DAY_1);
        long[] member = newMember(true);
        int threads = 10;
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(threads);
        List<Future<Void>> results = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                Callable<Void> task = () -> {
                    ready.countDown();
                    start.await();
                    attendance.attendToday(member[0], member[1]);
                    return null;
                };
                results.add(pool.submit(task));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            for (Future<Void> result : results) {
                result.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(db.queryForObject("SELECT COUNT(*) FROM attendance WHERE member_id = ?", Integer.class, member[0]))
                .isEqualTo(1);
        assertThat(totalPoints(member[0])).isEqualTo(2);
    }

    @Test
    void 누적_포인트로_레벨이_오르고_포인트가_회수돼도_내려가지_않는다() {
        onDay(DAY_1);
        long[] member = newMember(true);
        grantDirectly(member, "test:98:" + member[0], 98);

        attendance.attendToday(member[0], member[1]);
        assertThat(levelNumber(member[0])).isEqualTo(2);

        grantDirectly(member, "test:-20:" + member[0], -20);
        onDay(DAY_1.plusDays(1));
        attendance.attendToday(member[0], member[1]);

        assertThat(totalPoints(member[0])).isEqualTo(82);
        assertThat(levelNumber(member[0])).isEqualTo(2);
    }

    private void grantDirectly(long[] member, String idempotencyKey, int delta) {
        db.update(
                "INSERT INTO server_event (member_id, device_id, event_type, idempotency_key, occurred_at)"
                        + " VALUES (?, ?, 'TEST', ?, NOW(6))",
                member[0],
                member[1],
                idempotencyKey);
        long eventId =
                db.queryForObject("SELECT id FROM server_event WHERE idempotency_key = ?", Long.class, idempotencyKey);
        db.update(
                "INSERT INTO point (member_id, source_event_id, action_type, delta, created_at)"
                        + " VALUES (?, ?, 'TEST', ?, NOW(6))",
                member[0],
                eventId,
                delta);
    }

    /** 날짜를 넘겨 가며 출석을 검증하기 위한 시계 */
    static class MutableClock extends Clock {

        private volatile Instant now = Instant.parse("2026-12-01T00:00:00Z");

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
