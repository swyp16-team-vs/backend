package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.swyp.vs.auth.controller.KakaoUnlinkWebhookController;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkRequestValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MysqlUnlinkInboxTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    private static final String SUBJECT = "123";

    private static final long MEMBER_ID = 1L;

    private final WithdrawalService withdrawals = mock(WithdrawalService.class);

    private final WithdrawalProcessor processor = mock(WithdrawalProcessor.class);

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private MysqlUnlinkInbox inbox;

    private KakaoUnlinkWebhookController controller;

    @BeforeEach
    void setUp() {

        inbox = new MysqlUnlinkInbox(withdrawals, processor, clock);

        var validator = new KakaoUnlinkRequestValidator("10", "test-key");

        controller = new KakaoUnlinkWebhookController(validator, inbox);
    }

    @AfterEach
    void tearDown() {
        inbox.close();
    }

    /**
     * 회원이 존재하면 withdrawal_guard 에 데이터를 추가하고,
     * 회원 데이터 정리를 시작한다.
     */
    @Test
    void 웹훅을_접수하면_회원_정리를_진행한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW)).thenReturn(Optional.of(MEMBER_ID));

        // when
        inbox.receive(SUBJECT);

        // 비동기 회원 정리 작업 완료 대기
        inbox.close();

        // then
        var order = inOrder(withdrawals, processor);

        order.verify(withdrawals).acceptKakaoUnlink(SUBJECT, NOW);

        order.verify(processor).finishConfirmed(MEMBER_ID);
    }

    /**
     * 가입 대기 상태 또는 이미 삭제된 회원이면
     * 별도의 회원 정리를 실행하지 않는다.
     */
    @Test
    void 기존_회원이_없으면_회원_정리를_실행하지_않는다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW)).thenReturn(Optional.empty());

        // when
        inbox.receive(SUBJECT);

        inbox.close();

        // then
        verify(withdrawals).acceptKakaoUnlink(SUBJECT, NOW);

        verifyNoInteractions(processor);
    }

    /**
     * 유효한 웹훅의 DB 접수에 실패하면 503을 반환한다.
     * DB_접수에_실패하면_503을_반환한다
     */
    @Test
    void DB_접수에_실패하면_503_반환한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW)).thenThrow(new IllegalStateException("DB 접수 실패"));

        // when
        var response = controller.unlink("KakaoAK test-key", "10", SUBJECT, "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value()).isEqualTo(503);

        assertThat(response.getBody()).isNull();

        verify(withdrawals).acceptKakaoUnlink(SUBJECT, NOW);

        verifyNoInteractions(processor);
    }

    /**
     * DB 접수가 완료된 후 회원 정리에 실패하더라도
     * 카카오에는 정상 응답을 반환한다.
     */
    @Test
    void 회원_정리에_실패해도_200을_반환한다() {

        // given
        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW)).thenReturn(Optional.of(MEMBER_ID));

        doThrow(new IllegalStateException("회원 정리 실패")).when(processor).finishConfirmed(MEMBER_ID);

        // when
        var response = controller.unlink("KakaoAK test-key", "10", SUBJECT, "UNLINK_FROM_APPS");

        inbox.close();

        // then
        assertThat(response.getStatusCode().value()).isEqualTo(200);

        verify(withdrawals).acceptKakaoUnlink(SUBJECT, NOW);

        verify(processor).finishConfirmed(MEMBER_ID);
    }

    /**
     * 잘못된 어드민 키로 요청하면
     * 실제 탈퇴 처리를 시작하지 않는다.
     */
    @Test
    void 잘못된_어드민_키는_처리하지_않는다() {

        // when
        var response = controller.unlink("invalid", "10", SUBJECT, "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value()).isEqualTo(200);

        verifyNoInteractions(withdrawals, processor);
    }

    /**
     * 다른 카카오 앱에서 발생한 웹훅은 처리하지 않는다.
     */
    @Test
    void 앱_ID가_일치하지_않으면_처리하지_않는다() {

        // when
        var response = controller.unlink("KakaoAK test-key", "999", SUBJECT, "UNLINK_FROM_APPS");

        // then
        assertThat(response.getStatusCode().value()).isEqualTo(200);

        verifyNoInteractions(withdrawals, processor);
    }

    /**
     * 정상 요청: db 접수가 끝나기 전에는 응답이 대기한다. 접수가 끝나면 회원 정리가 아직 진행중이어도 200을 반환한다.
     * 거부 요청: 잘못된 admin key, app id 로 요청하면 UnlinkInbox.receive() 가 호출되지 않는다.
     */
    @Test
    void 웹훅은_DB_접수가_끝날_때까지_대기하고_회원_정리_완료_전에는_응답한다() throws Exception {
        // -> withdrawal_guard 접수 완료와 회원 정리 완료를 각각 제어하는 방식

        var acceptStarted = new CountDownLatch(1);
        var allowAcceptReturn = new CountDownLatch(1);
        var cleanupStarted = new CountDownLatch(1);
        var allowCleanupReturn = new CountDownLatch(1);

        when(withdrawals.acceptKakaoUnlink(SUBJECT, NOW)).thenAnswer(invocation -> {
            acceptStarted.countDown();
            allowAcceptReturn.await();
            return Optional.of(MEMBER_ID);
        });

        doAnswer(invocation -> {
                    cleanupStarted.countDown();
                    allowCleanupReturn.await();
                    return null;
                })
                .when(processor)
                .finishConfirmed(MEMBER_ID);

        try (var requests = Executors.newSingleThreadExecutor()) {
            try {
                var response =
                        requests.submit(() -> controller.unlink("KakaoAK test-key", "10", SUBJECT, "UNLINK_FROM_APPS"));

                // 1. DB 접수에 진입했지만 아직 반환하지 않았다.
                assertThat(acceptStarted.await(5, TimeUnit.SECONDS)).isTrue();

                // 이전 구현은 접수가 끝나지 않아도 2초 후 200을 반환했다.
                // 그 기한을 넘겨도 응답이 오지 않아야 한다.
                assertThrows(TimeoutException.class, () -> response.get(3, TimeUnit.SECONDS));
                verifyNoInteractions(processor);

                // 2. DB 접수는 완료시키고, 회원 정리는 시작한 상태에서 멈춰 둔다.
                allowAcceptReturn.countDown();
                assertThat(cleanupStarted.await(5, TimeUnit.SECONDS)).isTrue();

                // 3. 회원 정리를 풀어주기 전에도 200 응답을 받을 수 있어야 한다.
                var result = response.get(5, TimeUnit.SECONDS);
                assertThat(result.getStatusCode().value()).isEqualTo(200);
                assertThat(result.getBody()).isNull();
            } finally {
                // 검증이 실패해도 요청 스레드와 정리 작업이 종료될 수 있게 한다.
                allowAcceptReturn.countDown();
                allowCleanupReturn.countDown();
            }
        }
    }

    /**
     * 카카오 연결 해제 엡훅에서 잘못된 admin key, app id 가 올 때
     * Unlinkbox.receive() 는 호출되지 않는다.(withdrawal_guard 에 데이터를 추가하지 않는다.)
     */
    @Test
    void 잘못된_어드민_키는_인박스에_전달하지_않는다() {
        var mockInbox = mock(UnlinkInbox.class);
        var validator = new KakaoUnlinkRequestValidator("10", "test-key");
        var webhookController = new KakaoUnlinkWebhookController(validator, mockInbox);

        // 앱 ID는 정상이고 어드민 키만 잘못된 요청
        var response = webhookController.unlink("KakaoAK wrong-key", "10", SUBJECT, "UNLINK_FROM_APPS");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNull();
        verifyNoInteractions(mockInbox);
    }

    @Test
    void 앱_ID가_일치하지_않으면_인박스에_전달하지_않는다() {
        var mockInbox = mock(UnlinkInbox.class);
        var validator = new KakaoUnlinkRequestValidator("10", "test-key");
        var webhookController = new KakaoUnlinkWebhookController(validator, mockInbox);

        // 어드민 키는 정상이고 앱 ID만 잘못된 요청
        var response = webhookController.unlink("KakaoAK test-key", "999", SUBJECT, "UNLINK_FROM_APPS");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNull();
        verifyNoInteractions(mockInbox);
    }
}
