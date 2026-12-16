package com.swyp.vs.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.repository.MemberRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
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
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class NicknameConcurrencyTest {

    private static final String TARGET = "공정한 수달";

    @Autowired
    private NicknameService nicknameService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void 회원_100명이_동시에_같은_닉네임을_요청하면_한_명만_성공한다() throws Exception {

        // given
        int threadCount = 100;

        List<Long> memberIds = new ArrayList<>();

        // 테스트 회원 100명 생성
        for (long i = 1; i <= threadCount; i++) {

            long memberId = 1000L + i;

            createMember(memberId, "테스트회원" + i);

            memberIds.add(memberId);
        }

        // 모든 스레드의 준비 완료를 확인한다.
        CountDownLatch readyLatch = new CountDownLatch(threadCount);

        // 모든 스레드의 요청 시작 시점을 맞춘다.
        CountDownLatch startLatch = new CountDownLatch(1);

        // 성공 및 실패 횟수 집계
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger duplicateCount = new AtomicInteger();

        List<Future<Boolean>> results = new ArrayList<>();

        // when
        try (var executor = Executors.newFixedThreadPool(threadCount)) {

            for (Long memberId : memberIds) {

                Future<Boolean> result = executor.submit(() -> {

                    // 스레드 준비 완료
                    readyLatch.countDown();

                    // 시작 신호 대기
                    if (!startLatch.await(30, TimeUnit.SECONDS)) {
                        throw new AssertionError("동시 요청 시작 대기 시간 초과");
                    }

                    try {
                        // 실제 닉네임 변경 서비스 호출
                        nicknameService.changeNickname(memberId, new ChangeNicknameRequest(TARGET));

                        successCount.incrementAndGet();

                        return true;

                    } catch (BusinessException e) {

                        // 닉네임 중복 예외인지 확인
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE);

                        // HTTP 상태 코드 매핑 확인
                        assertThat(e.getErrorCode().status().value()).isEqualTo(409);

                        duplicateCount.incrementAndGet();

                        return false;
                    }
                });

                results.add(result);
            }

            // 100개의 스레드가 모두 준비될 때까지 대기
            try {
                assertThat(readyLatch.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                // 모든 요청 동시 시작
                startLatch.countDown();
            }

            // 모든 요청의 실행 결과 확인
            List<Boolean> successResults = new ArrayList<>();

            for (Future<Boolean> result : results) {
                successResults.add(result.get(60, TimeUnit.SECONDS));
            }

            // then

            // 1. 정확히 한 명만 성공해야 한다.
            assertThat(successCount.get()).isEqualTo(1);

            // 2. 나머지 99명은 닉네임 중복으로 실패해야 한다.
            assertThat(duplicateCount.get()).isEqualTo(99);

            // 3. 전체 요청이 정상적으로 처리되어야 한다.
            assertThat(successCount.get() + duplicateCount.get()).isEqualTo(threadCount);

            // 4. DB에서 동일한 닉네임이 하나만 존재해야 한다.
            Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM `member`
                WHERE nickname = ?
                """, Long.class, TARGET);

            assertThat(count).isEqualTo(1L);

            // 5. 성공 회원과 실패 회원의 실제 닉네임 검증
            for (int i = 0; i < memberIds.size(); i++) {

                Long memberId = memberIds.get(i);

                String expectedNickname = successResults.get(i) ? TARGET : "테스트회원" + (i + 1);

                assertThat(getNickname(memberId))
                        .as("회원 ID %d의 닉네임 검증", memberId)
                        .isEqualTo(expectedNickname);
            }

            // 테스트 결과 출력
            System.out.println("========== 닉네임 동시성 테스트 ==========");
            System.out.println("전체 요청 수 : " + threadCount);
            System.out.println("성공 요청 수 : " + successCount.get());
            System.out.println("중복 실패 수 : " + duplicateCount.get());
            System.out.println("DB 닉네임 개수 : " + count);
            System.out.println("=========================================");
        }
    }

    @Test
    void 두_회원이_동시에_같은_닉네임을_저장하면_한_명만_성공한다() throws Exception {

        // given
        String firstNickname = "침착한 토끼";
        String secondNickname = "다정한 펭귄";

        createMember(701L, firstNickname);
        createMember(702L, secondNickname);

        // 두 스레드의 실행 시점을 동기화한다.
        CyclicBarrier barrier = new CyclicBarrier(2);

        // when
        try (var executor = Executors.newFixedThreadPool(2)) {

            var resultA = executor.submit(() -> tryChangeNickname(701L, barrier));

            var resultB = executor.submit(() -> tryChangeNickname(702L, barrier));

            boolean firstSuccess = resultA.get(30, TimeUnit.SECONDS);

            boolean secondSuccess = resultB.get(30, TimeUnit.SECONDS);

            // then

            // 1. 정확히 한 명만 성공해야 한다.
            assertThat(firstSuccess).isNotEqualTo(secondSuccess);

            // 2. 성공한 회원은 변경된 닉네임을 유지한다.
            // 3. 실패한 회원은 기존 닉네임을 유지한다.
            assertThat(getNickname(701L)).isEqualTo(firstSuccess ? TARGET : firstNickname);

            assertThat(getNickname(702L)).isEqualTo(secondSuccess ? TARGET : secondNickname);

            // 4. DB에 동일한 닉네임이 하나만 존재해야 한다.
            Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM `member`
                WHERE nickname = ?
                """, Long.class, TARGET);

            assertThat(count).isEqualTo(1L);
        }
    }

    /**
     * 테스트용 디바이스와 회원을 생성한다.
     * 레벨과 이미지 정보는 Flyway V10의 초기 데이터를 사용한다.
     */
    private void createMember(long id, String nickname) {

        // 디바이스 생성
        jdbcTemplate.update("""
            INSERT INTO device (
                id,
                visitor_cookie_digest
            )
            VALUES (?, UNHEX(SHA2(?, 256)))
            """, id, "device-" + id);

        // 회원 생성
        int inserted = jdbcTemplate.update("""
            INSERT INTO `member` (
                id,
                kakao_subject,
                nickname,
                device_id,
                level_id,
                image_id
            )
            SELECT
                ?,
                ?,
                ?,
                ?,
                id,
                image_id
            FROM `level`
            WHERE level_number = 1
            """, id, "member-" + id, nickname, id);

        assertThat(inserted).isEqualTo(1);
    }

    /**
     * 독립적인 트랜잭션에서 닉네임 변경을 시도한다.
     */
    private boolean tryChangeNickname(long memberId, CyclicBarrier barrier) {

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        try {
            transaction.executeWithoutResult(status -> {

                // 두 트랜잭션이 모두 변경 전 상태를 조회하도록 한다.
                assertThat(memberRepository.existsByNickname(TARGET)).isFalse();

                try {
                    // 두 요청의 중복 조회가 모두 끝날 때까지 대기한다.
                    barrier.await(10, TimeUnit.SECONDS);

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();

                    throw new AssertionError("동시성 테스트 중 인터럽트 발생", e);

                } catch (Exception e) {
                    throw new AssertionError("두 요청의 동기화에 실패했습니다.", e);
                }

                // 실제 닉네임 변경 서비스 호출
                nicknameService.changeNickname(memberId, new ChangeNicknameRequest(TARGET));
            });

            return true;

        } catch (BusinessException e) {

            // 실패 원인이 닉네임 중복인지 검증한다.
            assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE);

            // 닉네임 중복 에러 코드에 매핑된 HTTP 상태를 검증한다.
            assertThat(e.getErrorCode().status().value()).isEqualTo(409);

            return false;
        }
    }

    /**
     * 트랜잭션이 종료된 이후 실제 DB에 저장된 닉네임을 조회한다.
     */
    private String getNickname(long memberId) {
        return memberRepository.findById(memberId).orElseThrow().getNickname();
    }
}
