package com.swyp.vs.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.repository.MemberRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=validate",
            "spring.datasource.hikari.maximum-pool-size=10"
        })
class NicknameConcurrencyTest {

    private static final long FIRST_ID = 701L;
    private static final long SECOND_ID = 702L;
    private static final String FIRST_NICKNAME = "침착한 토끼";
    private static final String SECOND_NICKNAME = "다정한 펭귄";
    private static final String TARGET = "공정한 수달";

    private static final Logger log = LoggerFactory.getLogger(NicknameConcurrencyTest.class);

    private long deadlocksBefore;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MemberRepository members;

    @Autowired
    private NicknameService service;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        // 고정 id와 전역 닉네임 사용 수를 검증하므로 빈 DB에서 시작한다.
        DatabaseCleaner.clean(jdbc);
        // 두 회원의 생성은 이곳에서만 수행한다.
        createMember(FIRST_ID, FIRST_NICKNAME);
        createMember(SECOND_ID, SECOND_NICKNAME);

        // deadlock : 데드락 누적 횟수(테스트전)
        deadlocksBefore = readDeadlockCount();
    }

    @AfterEach
    void tearDown(TestInfo testInfo) {
        try {
            long deadlocksAfter = readDeadlockCount();
            long increase = deadlocksAfter - deadlocksBefore;

            log.info(
                    "[{}} InnoDB 데드락: 시작={}, 종료={}, 증가={}",
                    testInfo.getDisplayName(),
                    deadlocksBefore,
                    deadlocksAfter,
                    increase);

            if (increase > 0) {
                String status =
                        jdbc.queryForObject("SHOW ENGINE INNODB STATUS", (rs, rowNum) -> rs.getString("Status"));

                log.warn(
                        "[{}] 데드락 {}건 감지. 최근 데드락 상세:\n{}",
                        testInfo.getDisplayName(),
                        increase,
                        latestDeadlockSection(status));
            }
        } finally {
            DatabaseCleaner.clean(jdbc); // 테스트 데이터 정리
        }
    }
    // InnoDB가 데드락을 한 건 감지할 때마다 Innodb_deadlocks라는 누적 카운터를 1 올린다.
    // 이 함수는 누적 카운트를 읽어오는 함수.
    private long readDeadlockCount() {
        return jdbc.queryForObject("""
            SELECT `COUNT`
            FROM information_schema.INNODB_METRICS
            WHERE NAME = 'lock_deadlocks'
            """, Long.class);
    }
    // 긴 보고서에서 LATEST DETECTED DEADLOCK 다음부터 TRANSACTIONS 섹션 직전까지 잘라낸다.
    // -> 어떤 SQL 이 어떤 잠금을 보유했고, 어떤 잠금을 기다렸는지 나온다.
    private String latestDeadlockSection(String status) {
        String report = status.replace("\r\n", "\n");
        int start = report.indexOf("LATEST DETECTED DEADLOCK");

        if (start < 0) {
            // 예상한 섹션을 찾지 못하면 진단 정보가 유실되지 않도록 원문 남기기
            return report;
        }

        int end = report.indexOf("\n------------\nTRANSACTIONS\n", start);
        return end < 0 ? report.substring(start) : report.substring(start, end);
    }

    @RepeatedTest(value = 100, name = "{displayName} [{currentRepetition}/{totalRepetitions}]")
    void 두_회원이_같은_닉네임을_저장하면_한_명만_성공한다(RepetitionInfo repetition) throws Exception {
        String round = "[반복 %d/%d]".formatted(repetition.getCurrentRepetition(), repetition.getTotalRepetitions());

        assertThat(saved(FIRST_ID))
                .as("%s[초기 상태] 회원 %d의 기존 닉네임", round, FIRST_ID)
                .isEqualTo(FIRST_NICKNAME);
        assertThat(saved(SECOND_ID))
                .as("%s[초기 상태] 회원 %d의 기존 닉네임", round, SECOND_ID)
                .isEqualTo(SECOND_NICKNAME);
        assertThat(countTarget()).as("%s[초기 상태] '%s' 사용 회원 수", round, TARGET).isZero();

        var gate = new CyclicBarrier(2);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> attempt(FIRST_ID, gate, round));
            var second = pool.submit(() -> attempt(SECOND_ID, gate, round));

            // 첫 번째 Future가 실패해도 두 번째 Future의 원인을 함께 수집한다.
            List<Throwable> failures = new ArrayList<>();
            boolean firstWon = awaitResult(first, FIRST_ID, round, failures);
            boolean secondWon = awaitResult(second, SECOND_ID, round, failures);

            if (!failures.isEmpty()) {
                // Gradle 로그는 suppressed를 출력하지 않으므로 첫 실패를 cause로 둔다.
                var error = new AssertionError(
                        round + "[경쟁 실행] 회원별 오류 %d건을 확인하세요.".formatted(failures.size()), failures.getFirst());
                failures.stream().skip(1).forEach(error::addSuppressed);
                throw error;
            }

            assertThat(firstWon)
                    .as("%s[승패 검증] 회원 %d 성공=%s, 회원 %d 성공=%s", round, FIRST_ID, firstWon, SECOND_ID, secondWon)
                    .isNotEqualTo(secondWon);

            assertThat(saved(FIRST_ID))
                    .as("%s[최종 DB 상태] 회원 %d의 닉네임", round, FIRST_ID)
                    .isEqualTo(firstWon ? TARGET : FIRST_NICKNAME);
            assertThat(saved(SECOND_ID))
                    .as("%s[최종 DB 상태] 회원 %d의 닉네임", round, SECOND_ID)
                    .isEqualTo(secondWon ? TARGET : SECOND_NICKNAME);
            assertThat(countTarget())
                    .as("%s[최종 DB 상태] '%s' 사용 회원 수", round, TARGET)
                    .isEqualTo(1L);
        }
    }

    @Test
    void DB_연결_2개로_동시에_200명이_같은_닉네임을_요청하면_한_명만_성공한다() throws Exception {
        int requestCount = 200;
        List<Long> memberIds = new ArrayList<>();

        for (int i = 0; i < requestCount; i++) {
            long memberId = 1001L + i;
            createMember(memberId, "테스트회원" + (i + 1));
            memberIds.add(memberId);
        }

        assertThat(countTarget()).as("요청 전 목표 닉네임 사용 회원 수").isZero();

        var ready = new CountDownLatch(requestCount);
        var start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (long memberId : memberIds) {
                results.add(executor.submit(() -> {
                    // DB 연결을 얻기 전에 대기해야 200개 요청이 모두 준비될 수 있다.
                    ready.countDown();
                    assertThat(start.await(30, TimeUnit.SECONDS))
                            .as("[회원 %d] 시작 신호 수신", memberId)
                            .isTrue();

                    try {
                        var response = service.changeNickname(memberId, new ChangeNicknameRequest(TARGET));
                        assertThat(response.nickname())
                                .as("[회원 %d] 성공 응답의 닉네임", memberId)
                                .isEqualTo(TARGET);
                        return true;
                    } catch (BusinessException e) {
                        assertDuplicate(e, "[회원 %d][서비스 호출]".formatted(memberId));
                        return false;
                    }
                }));
            }

            try {
                assertThat(ready.await(30, TimeUnit.SECONDS))
                        .as("200개 요청이 모두 시작 대기에 도달했는지")
                        .isTrue();
            } finally {
                start.countDown();
            }

            // 전체 요청에 하나의 마감 시간을 적용한다.
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            List<Boolean> outcomes = new ArrayList<>();
            for (int i = 0; i < results.size(); i++) {
                try {
                    long remaining = deadline - System.nanoTime();
                    outcomes.add(results.get(i).get(remaining, TimeUnit.NANOSECONDS));
                } catch (ExecutionException e) {
                    throw new AssertionError("[회원 %d] 닉네임 변경 작업 실패".formatted(memberIds.get(i)), e.getCause());
                } catch (TimeoutException e) {
                    throw new AssertionError("200개 요청이 60초 안에 완료되지 않았습니다.", e);
                }
            }

            assertThat(outcomes).filteredOn(won -> won).as("성공 요청 수").hasSize(1);
            assertThat(outcomes).filteredOn(won -> !won).as("닉네임 중복 요청 수").hasSize(199);
            assertThat(countTarget()).as("DB에서 목표 닉네임을 사용하는 회원 수").isEqualTo(1L);

            for (int i = 0; i < memberIds.size(); i++) {
                long memberId = memberIds.get(i);
                String expected = outcomes.get(i) ? TARGET : "테스트회원" + (i + 1);
                assertThat(saved(memberId))
                        .as("[회원 %d] 요청 처리 후 저장된 닉네임", memberId)
                        .isEqualTo(expected);
            }
        }
    }

    private boolean attempt(long memberId, CyclicBarrier gate, String round) {
        String member = "%s[회원 %d]".formatted(round, memberId);

        var tx = new TransactionTemplate(transactionManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        try {
            tx.executeWithoutResult(status -> {
                boolean exists;
                try {
                    exists = members.existsByNickname(TARGET);
                } catch (RuntimeException e) {
                    throw new AssertionError(member + "[트랜잭션 사전 조회] 조회 실패", e);
                }

                assertThat(exists)
                        .as("%s[트랜잭션 사전 조회] '%s' 사용 여부", member, TARGET)
                        .isFalse();

                try {
                    gate.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(member + "[배리어 대기] 인터럽트 발생", e);
                } catch (TimeoutException | BrokenBarrierException e) {
                    throw new AssertionError(member + "[배리어 대기] 두 요청의 동기화 실패", e);
                }

                try {
                    var response = service.changeNickname(memberId, new ChangeNicknameRequest(TARGET));
                    assertThat(response.nickname())
                            .as("%s[서비스 응답] 변경된 닉네임", member)
                            .isEqualTo(TARGET);
                } catch (BusinessException e) {
                    assertDuplicate(e, member + "[서비스 호출]");
                    // 예외가 트랜잭션 밖으로 전파되어 패자의 변경이 롤백되게 한다.
                    throw e;
                } catch (RuntimeException e) {
                    throw new AssertionError(member + "[서비스 호출] 예상하지 못한 예외", e);
                }
            });
            return true;
        } catch (BusinessException e) {
            // 서비스에서 중복 오류임을 검증했고 트랜잭션이 종료됐다.
            return false;
        } catch (RuntimeException e) {
            throw new AssertionError(member + "[트랜잭션 시작 또는 종료] 처리 실패", e);
        }
    }

    private boolean awaitResult(Future<Boolean> result, long memberId, String round, List<Throwable> failures)
            throws InterruptedException {
        String member = "%s[회원 %d]".formatted(round, memberId);
        try {
            return result.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            failures.add(new AssertionError(member + "[작업 결과] 실행 실패", e.getCause()));
        } catch (TimeoutException e) {
            result.cancel(true);
            failures.add(new AssertionError(member + "[작업 결과] 30초 대기 초과", e));
        }
        // 호출자가 failures를 먼저 검사하므로 이 값은 승패 검증에 쓰이지 않는다.
        return false;
    }

    @Test
    void 회원_100명이_동시에_같은_닉네임을_요청하면_한_명만_성공한다() throws Exception {
        int threadCount = 100;
        List<Long> memberIds = new ArrayList<>();

        for (int i = 1; i <= threadCount; i++) {
            long memberId = 1000L + i;
            createMember(memberId, "테스트회원" + i);
            memberIds.add(memberId);
        }

        var ready = new CountDownLatch(threadCount);
        var start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        try (var pool = Executors.newFixedThreadPool(threadCount)) {
            for (long memberId : memberIds) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(30, TimeUnit.SECONDS))
                            .as("[회원 %d] 시작 신호 수신", memberId)
                            .isTrue();

                    try {
                        service.changeNickname(memberId, new ChangeNicknameRequest(TARGET));
                        return true;
                    } catch (BusinessException e) {
                        assertDuplicate(e, "[회원 %d][서비스 호출]".formatted(memberId));
                        return false;
                    }
                }));
            }

            try {
                assertThat(ready.await(30, TimeUnit.SECONDS))
                        .as("[100명 테스트] 전체 작업 준비 완료")
                        .isTrue();
            } finally {
                start.countDown();
            }

            int successCount = 0;
            for (int i = 0; i < memberIds.size(); i++) {
                long memberId = memberIds.get(i);
                boolean won = results.get(i).get(60, TimeUnit.SECONDS);
                if (won) {
                    successCount++;
                }

                assertThat(saved(memberId))
                        .as("[최종 DB 상태] 회원 %d의 닉네임", memberId)
                        .isEqualTo(won ? TARGET : "테스트회원" + (i + 1));
            }

            // false는 중복 오류와 409 매핑을 확인한 경우에만 반환한다.
            assertThat(successCount).as("성공 회원 수").isEqualTo(1);
            assertThat(countTarget()).as("목표 닉네임 사용 회원 수").isEqualTo(1L);
        }
    }

    private void assertDuplicate(BusinessException e, String stage) {
        if (e.getErrorCode() != MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE) {
            throw new AssertionError(
                    stage + " 중복 오류를 예상했으나 실제 오류는 " + e.getErrorCode().name(), e);
        }

        assertThat(e.getErrorCode().status().value())
                .as("%s 중복 오류의 HTTP 상태 매핑", stage)
                .isEqualTo(409);
    }

    private void createMember(long id, String nickname) {
        try {
            jdbc.update("""
                    INSERT INTO device (id, visitor_cookie_digest)
                    VALUES (?, UNHEX(SHA2(?, 256)))
                    """, id, "device-" + id);

            int inserted = jdbc.update("""
                    INSERT INTO `member` (
                        id, kakao_subject, nickname, device_id, level_id, img_profile
                    )
                    SELECT ?, ?, ?, ?, id, 1
                    FROM `level`
                    WHERE level_number = 1
                    """, id, "member-" + id, nickname, id);

            assertThat(inserted).as("[회원 준비][회원 %d] 레벨 1로 생성된 회원 수", id).isEqualTo(1);
        } catch (RuntimeException e) {
            throw new AssertionError("[회원 준비][회원 %d] 생성 실패".formatted(id), e);
        }
    }

    private String saved(long memberId) {
        return members.findById(memberId).orElseThrow().getNickname();
    }

    private long countTarget() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM `member` WHERE nickname = ?", Long.class, TARGET);
    }
}
