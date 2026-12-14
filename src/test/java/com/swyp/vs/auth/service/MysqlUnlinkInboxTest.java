package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.Mockito.*;

import com.swyp.vs.auth.controller.KakaoUnlinkWebhookController;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkRequestValidator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MysqlUnlinkInboxTest {

    private static final Instant NOW =
        Instant.parse("2026-12-15T00:00:00Z");

    private static final String SUBJECT = "123";

    private static final long MEMBER_ID = 1L;

    private final WithdrawalService withdrawals =
        mock(WithdrawalService.class);

    private final WithdrawalProcessor processor =
        mock(WithdrawalProcessor.class);

    private final Clock clock =
        Clock.fixed(NOW, ZoneOffset.UTC);

    private MysqlUnlinkInbox inbox;

    private KakaoUnlinkWebhookController controller;

    @BeforeEach
    void setUp() {

        inbox = new MysqlUnlinkInbox(
            withdrawals,
            processor,
            clock);

        var validator = new KakaoUnlinkRequestValidator(
            "10",
            "test-key");

        controller = new KakaoUnlinkWebhookController(
            validator,
            inbox);
    }

    @AfterEach
    void tearDown() {
        inbox.close();
    }

    /**
     * 회원이 존재하면 DB에 연결 해제를 접수하고
     * 회원 데이터 정리를 시작한다.
     */
    @Test
    void 웹훅을_접수하면_회원_정리를_진행한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenReturn(Optional.of(MEMBER_ID));

        // when
        inbox.receive(SUBJECT);

        // 비동기 회원 정리 작업 완료 대기
        inbox.close();

        // then
        var order = inOrder(withdrawals, processor);

        order.verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        order.verify(processor)
            .finishConfirmed(MEMBER_ID);
    }

    /**
     * 가입 대기 상태 또는 이미 삭제된 회원이면
     * 별도의 회원 정리를 실행하지 않는다.
     */
    @Test
    void 기존_회원이_없으면_회원_정리를_실행하지_않는다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenReturn(Optional.empty());

        // when
        inbox.receive(SUBJECT);

        inbox.close();

        // then
        verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        verifyNoInteractions(processor);
    }

    /**
     * DB 접수에 실패해도 카카오에는 200을 반환한다.
     * 접수되지 않은 회원의 삭제 작업은 실행하지 않는다.
     */
    @Test
    void DB_접수에_실패해도_200을_반환한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenThrow(new IllegalStateException("DB 접수 실패"));

        // when
        var response = controller.unlink(
            "KakaoAK test-key",
            "10",
            SUBJECT,
            "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value())
            .isEqualTo(200);

        assertThat(response.getBody()).isNull();

        verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        verifyNoInteractions(processor);
    }

    /**
     * DB 접수가 완료된 후 회원 정리에 실패하더라도
     * 카카오에는 정상 응답을 반환한다.
     */
    @Test
    void 회원_정리에_실패해도_200을_반환한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenReturn(Optional.of(MEMBER_ID));

        doThrow(new IllegalStateException("회원 정리 실패"))
            .when(processor)
            .finishConfirmed(MEMBER_ID);

        // when
        var response = controller.unlink(
            "KakaoAK test-key",
            "10",
            SUBJECT,
            "UNLINK_FROM_APPS");

        inbox.close();

        // then
        assertThat(response.getStatusCode().value())
            .isEqualTo(200);

        verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        verify(processor)
            .finishConfirmed(MEMBER_ID);
    }

    /**
     * 잘못된 어드민 키로 요청하면
     * 실제 탈퇴 처리를 시작하지 않는다.
     */
    @Test
    void 잘못된_어드민_키는_처리하지_않는다() {

        // when
        var response = controller.unlink(
            "invalid",
            "10",
            SUBJECT,
            "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value())
            .isEqualTo(200);

        verifyNoInteractions(withdrawals, processor);
    }

    /**
     * 다른 카카오 앱에서 발생한 웹훅은 처리하지 않는다.
     */
    @Test
    void 앱_ID가_일치하지_않으면_처리하지_않는다() {

        // when
        var response = controller.unlink(
            "KakaoAK test-key",
            "999",
            SUBJECT,
            "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value())
            .isEqualTo(200);

        verifyNoInteractions(withdrawals, processor);
    }

    /**
     * DB 접수 작업이 지연되어도 3초 이내에 응답한다.
     * 응답 후에도 진행 중인 DB 접수 작업은 계속 수행한다.
     */
    @Test
    void DB_접수가_지연되어도_삼초_안에_응답한다() {

        // given
        var release = new CountDownLatch(1);

        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenAnswer(invocation -> {

                if (!release.await(6, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("테스트 대기 시간 초과");
                }

                return Optional.of(MEMBER_ID);
            });

        try {
            // when & then
            assertTimeout(Duration.ofSeconds(3), () -> {

                var response = controller.unlink(
                    "KakaoAK test-key",
                    "10",
                    SUBJECT,
                    "UNLINK_FROM_APPS");

                assertThat(response.getStatusCode().value())
                    .isEqualTo(200);
            });

            // DB 접수가 끝나기 전에는 회원을 정리하지 않는다.
            verifyNoInteractions(processor);

        } finally {

            release.countDown();

            inbox.close();
        }

        // 응답 이후에도 접수 작업은 계속 진행되어야 한다.
        verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        verify(processor)
            .finishConfirmed(MEMBER_ID);
    }

    /**
     * DB 접수가 완료되면 회원 정리 완료를 기다리지 않고 응답한다.
     */
    @Test
    void 회원_정리가_지연되어도_DB_접수_완료_후_응답한다() {

        // given
        var release = new CountDownLatch(1);

        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW))
            .thenReturn(Optional.of(MEMBER_ID));

        doAnswer(invocation -> {

            if (!release.await(6, TimeUnit.SECONDS)) {
                throw new IllegalStateException("테스트 대기 시간 초과");
            }

            return null;

        }).when(processor).finishConfirmed(MEMBER_ID);

        try {
            // when & then
            assertTimeout(Duration.ofSeconds(1), () -> {

                var response = controller.unlink(
                    "KakaoAK test-key",
                    "10",
                    SUBJECT,
                    "UNLINK_FROM_APPS");

                assertThat(response.getStatusCode().value())
                    .isEqualTo(200);
            });

        } finally {

            release.countDown();

            inbox.close();
        }

        verify(withdrawals)
            .acceptKakaoUnlink(SUBJECT, NOW);

        verify(processor)
            .finishConfirmed(MEMBER_ID);
    }
}
