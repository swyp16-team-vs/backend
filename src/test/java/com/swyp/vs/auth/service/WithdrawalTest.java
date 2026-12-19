package com.swyp.vs.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;

import com.swyp.vs.auth.config.KakaoAuthProperties;
import com.swyp.vs.auth.domain.WithdrawalGuard;
import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.repository.RefreshTokenRepository;
import com.swyp.vs.auth.repository.WithdrawalGuardRepository;
import com.swyp.vs.auth.service.oauth.KakaoDisconnectClient;
import com.swyp.vs.member.MemberQuery;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class WithdrawalTest {
    final MemberQuery members = mock(MemberQuery.class);

    final WithdrawalGuardRepository guards = mock(WithdrawalGuardRepository.class);

    final OauthLoginAttemptRepository attempts = mock(OauthLoginAttemptRepository.class);

    final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);

    final KakaoDisconnectClient kakao = mock(KakaoDisconnectClient.class);

    final Instant now = Instant.parse("2026-12-14T00:00:00Z");

    final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    final WithdrawalGuard guard = WithdrawalGuard.request(1, new byte[32], now);

    final WithdrawalService service = new WithdrawalService(
            attempts, tokens, guards, members, clock, Base64.getEncoder().encodeToString(new byte[32]));

    final WithdrawalProcessor processor = new WithdrawalProcessor(
            members, guards, attempts, kakao, clock, new TransactionTemplate(mock(PlatformTransactionManager.class)));

    /**
     * 회원 행 잠금과 카카오 회원번호 조회가 성공하도록 설정한다.
     * 기본 탈퇴 기록을 준비해 후속 처리와 재시도를 검증한다.
     */
    WithdrawalTest() {

        when(members.lockForSessionChange(1)).thenReturn(true);

        when(members.findWithdrawalSubject(1)).thenReturn(Optional.of("123"));

        when(guards.findByMemberIdForUpdate(1)).thenReturn(Optional.of(guard));
    }

    /**
     * 서비스 탈퇴 후 웹훅이 오면 최초 접수만 저장한다.
     * 두 경로가 같은 기록을 쓰고 카카오를 다시 호출하지 않는지 확인한다.
     */
    @Test
    void 서비스_탈퇴_후_웹훅이_오면_최초_접수만_저장한다() {

        // given
        when(members.findAtUnlink("123", now)).thenReturn(Optional.of(new MemberQuery.Account(1, "회원")));

        var saved = new AtomicReference<WithdrawalGuard>();

        when(guards.findByMemberIdForUpdate(1)).thenAnswer(i -> Optional.ofNullable(saved.get()));

        when(guards.save(any())).thenAnswer(i -> {
            saved.set(i.getArgument(0));

            return saved.get();
        });

        // when
        service.requestWithdrawal(1);

        assertThat(saved.get().getNextRetryAt()).isEqualTo(now);

        service.acceptKakaoUnlink("123", now);

        // then
        verify(guards).save(any());

        assertThat(saved.get().getUnlinkedAt()).isEqualTo(now);

        processor.process(1);

        verifyNoInteractions(kakao);

        verify(members).deleteWithdrawnMember(eq(1L), any());
    }

    /**
     * 가입 대기 중 웹훅은 가입 토큰만 무효화한다. kakao_signup 토큰
     * 회원 세션과 탈퇴 기록에는 접근하지 않는지 확인한다.
     */
    @Test
    void 가입_대기중_웹훅은_가입토큰만_무효화한다() {

        // when
        service.acceptKakaoUnlink("123", now);

        // then
        verify(attempts).invalidateAtUnlink("123", now, now);

        verifyNoInteractions(guards, tokens, kakao);
    }

    /**
     * 중복 웹훅은 기존 접수를 사용하고 외부 호출을 생략한다.
     * 회원 삭제 후 완료 시각과 회원 연결 해제를 확인한다.
     */
    @Test
    void 중복_웹훅은_기존_접수를_사용하고_외부_호출을_생략한다() {

        // given
        when(members.findAtUnlink("123", now)).thenReturn(Optional.of(new MemberQuery.Account(1, "회원")));

        // when
        service.acceptKakaoUnlink("123", now);
        service.acceptKakaoUnlink("123", now);

        // then
        verify(guards, never()).save(any());

        verify(tokens, times(2)).revokeAllActiveByMemberId(1L, now);

        processor.process(1);

        verifyNoInteractions(kakao);

        assertThat(guard.getCompletedAt()).isEqualTo(now);

        assertThat(guard.getMemberId()).isNull();
    }

    /**
     * 연결 해제 실패 시 삭제를 보류하고 재시도한다.
     * 두 번째 시도에서 회원을 삭제하고 제한 만료 시각을 유지하는지 확인한다.
     */
    @Test
    void 연결_해제_실패시_삭제를_보류하고_재시도한다() {

        // given
        doThrow(new IllegalStateException()).doNothing().when(kakao).unlink("123");

        // when
        assertThrows(IllegalStateException.class, () -> processor.process(1));

        // then
        verify(members, never()).deleteWithdrawnMember(eq(1L), any());

        assertThat(guard.getCompletedAt()).isNull();

        assertThat(guard.getNextRetryAt()).isEqualTo(now.plusSeconds(60));

        // 1분 경과 후 재시도
        var later = new WithdrawalProcessor(
                members,
                guards,
                attempts,
                kakao,
                Clock.offset(clock, Duration.ofMinutes(1)),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));

        later.process(1);

        verify(members).deleteWithdrawnMember(1, now.plusSeconds(60));

        assertThat(guard.getExpiresAt()).isEqualTo(now.plusSeconds(60).plus(Duration.ofDays(30)));
    }

    /**
     * 멤버 탈퇴 요청으로 카카오 호출 하는 과정에서 웹훅이 도착하여 회원을 삭제
     * 그렇다면 멤버 탈퇴 요청에 대한 응답은 202가 아닌 204가 나와야한다.
     */
    @Test
    void 카카오_호출_실패_전에_웹훅이_회원을_삭제했으면_탈퇴_처리를_정상_종료한다() {
        // 첫 조회는 직접 탈퇴의 작업 예약 시점, 두 번째는 호출 실패 후 재확인 시점이다.
        when(members.lockForSessionChange(1L)).thenReturn(true, false);
        doThrow(new IllegalStateException("카카오 연결 해제 응답 타임아웃")).when(kakao).unlink("123");

        assertDoesNotThrow(() -> processor.process(1L));

        verify(kakao).unlink("123");
        verify(members, times(2)).lockForSessionChange(1L);
        verify(members, never()).deleteWithdrawnMember(eq(1L), any());
    }

    /**
     * 가입 시 탈퇴 때와 같은 식별값으로 제한을 확인한다.
     * 동일한 카카오 회원번호와 다른 회원번호의 결과를 비교한다.
     */
    @Test
    void 가입시_탈퇴때와_같은_식별값으로_제한을_확인한다() {

        // given
        when(guards.findByMemberIdForUpdate(1)).thenReturn(Optional.empty());

        when(guards.save(any())).thenAnswer(i -> i.getArgument(0));

        service.requestWithdrawal(1);

        var captured = ArgumentCaptor.forClass(WithdrawalGuard.class);

        verify(guards).save(captured.capture());

        when(guards.existsBySubjectDigestAndExpiresAtAfter(captured.getValue().getSubjectDigest(), now))
                .thenReturn(true);

        // when & then
        assertThat(service.bonusRestricted("123", now)).isTrue();

        assertThat(service.bonusRestricted("456", now)).isFalse();
    }

    /**
     * 삭제 도중 장애가 발생해도 이전 트랜잭션의 해제 확인은 남는다.
     * 재시도 시 카카오를 재호출하지 않고 회원 삭제만 완료한다.
     */
    @Test
    void 정리_실패_후에는_카카오를_다시_호출하지_않는다() {

        // given
        doThrow(new IllegalStateException()).doNothing().when(members).deleteWithdrawnMember(eq(1L), any());

        // when
        assertThrows(IllegalStateException.class, () -> processor.process(1));

        // then
        assertThat(guard.getUnlinkedAt()).isEqualTo(now);

        assertThat(guard.getRetryCount()).isOne();

        var later = new WithdrawalProcessor(
                members,
                guards,
                attempts,
                kakao,
                Clock.offset(clock, Duration.ofMinutes(1)),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));

        later.process(1);

        // 최초 연결 해제 호출 한 번만 수행한다.
        verify(kakao).unlink("123");

        assertThat(guard.getCompletedAt()).isNotNull();
    }

    /**
     * 회원이 탈퇴를 요청하면 가입 대기 토큰을 무효화하고
     * 작성한 사연을 숨긴 뒤 전체 기기의 Refresh Token을 폐기한다.
     * 카카오 연결 해제와 회원 삭제는 후속 처리에서 실행한다.
     */
    @Test
    void 탈퇴를_접수하면_사연을_숨기고_전체_세션을_폐기한다() {

        // given
        when(guards.findByMemberIdForUpdate(1)).thenReturn(Optional.empty());

        when(guards.save(any())).thenAnswer(i -> i.getArgument(0));

        // when
        service.requestWithdrawal(1L);

        // then
        verify(attempts).invalidatePendingSignupTokens("123", now);

        verify(members).lockForSessionChange(1L);

        verify(guards).save(any(WithdrawalGuard.class));

        verify(members).hideAuthoredPolls(1L);

        verify(tokens).revokeAllActiveByMemberId(1L, now);

        // 접수 단계에서는 실제 회원 삭제를 실행하지 않는다.
        verify(members, never()).deleteWithdrawnMember(anyLong(), any());

        // 카카오 연결 해제도 후속 처리 단계에서 실행한다.
        verifyNoInteractions(kakao);
    }

    /**
     * 카카오 연결 해제에 실패한 직후에는 재시도할 수 없다.
     * 재시도 예정 시각 이전에 실행해도 외부 API를 다시 호출하지 않는다.
     */
    @Test
    void 재시도_예정_시각_이전에는_다시_실행하지_않는다() {

        // given
        doThrow(new IllegalStateException("카카오 연결 해제 실패")).when(kakao).unlink("123");

        // 최초 처리 실패
        assertThrows(IllegalStateException.class, () -> processor.process(1L));

        assertThat(guard.getRetryCount()).isOne();

        assertThat(guard.getNextRetryAt()).isEqualTo(now.plusSeconds(60));

        // 59초 경과
        var early = new WithdrawalProcessor(
                members,
                guards,
                attempts,
                kakao,
                Clock.offset(clock, Duration.ofSeconds(59)),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));

        // when & then
        assertThrows(IllegalStateException.class, () -> early.process(1L));

        // 최초 호출 이후 추가 호출이 없어야 한다.
        verify(kakao, times(1)).unlink("123");

        verify(members, never()).deleteWithdrawnMember(anyLong(), any());

        // 재시도 횟수와 예정 시각도 변경되면 안 된다.
        assertThat(guard.getRetryCount()).isOne();

        assertThat(guard.getNextRetryAt()).isEqualTo(now.plusSeconds(60));

        assertThat(guard.getCompletedAt()).isNull();
    }

    /**
     * 탈퇴 후속 처리 실패 횟수에 따라 재시도 간격이 증가한다.
     * 네 번째 실패부터는 1시간 간격을 유지한다.
     */
    @Test
    void 실패_횟수에_따라_재시도_간격이_증가한다() {

        // given
        long[] delays = {60, 300, 900, 3600, 3600};

        Instant current = now;

        // when & then
        for (int i = 0; i < delays.length; i++) {

            assertThat(guard.claim(current)).isTrue();

            guard.failed(current);

            assertThat(guard.getRetryCount()).isEqualTo(i + 1);

            assertThat(guard.getNextRetryAt()).isEqualTo(current.plusSeconds(delays[i]));

            assertThat(guard.getCompletedAt()).isNull();

            assertThat(guard.getUnlinkedAt()).isNull();

            // 다음 재시도 예정 시각으로 이동
            current = current.plusSeconds(delays[i]);
        }
    }
    /**
     * 스케줄러가 재시도 대상 회원을 조회하여
     * 이전에 실패한 카카오 연결 해제와 회원 삭제를 완료한다.
     */
    @Test
    void 스케줄러가_미완료_탈퇴를_재처리한다() {

        // given
        doThrow(new IllegalStateException("카카오 연결 해제 실패"))
                .doNothing()
                .when(kakao)
                .unlink("123");

        // 최초 탈퇴 후속 처리 실패
        assertThrows(IllegalStateException.class, () -> processor.process(1L));

        assertThat(guard.getRetryCount()).isOne();

        assertThat(guard.getCompletedAt()).isNull();

        Instant retryAt = now.plusSeconds(60);

        var later = new WithdrawalProcessor(
                members,
                guards,
                attempts,
                kakao,
                Clock.offset(clock, Duration.ofMinutes(1)),
                new TransactionTemplate(mock(PlatformTransactionManager.class)));

        // 재시도 대상 회원 조회
        when(guards.pending(retryAt, PageRequest.of(0, 100))).thenReturn(List.of(1L));

        // when
        later.retry();

        // then
        verify(guards).pending(retryAt, PageRequest.of(0, 100));

        // 최초 실패 1회 + 재시도 성공 1회
        verify(kakao, times(2)).unlink("123");

        verify(attempts).deleteForWithdrawal("123");

        verify(members).deleteWithdrawnMember(1L, retryAt);

        assertThat(guard.getUnlinkedAt()).isEqualTo(retryAt);

        assertThat(guard.getCompletedAt()).isEqualTo(retryAt);

        assertThat(guard.getMemberId()).isNull();

        assertThat(guard.getNextRetryAt()).isNull();

        assertThat(guard.getExpiresAt()).isEqualTo(retryAt.plus(Duration.ofDays(30)));
    }

    /**
     *
     */
    @Test
    void 연결_해제_응답이_유실된_뒤_재시도에서_마이너스101을_받으면_탈퇴를_완료한다() {
        var properties = mock(KakaoAuthProperties.class);
        when(properties.primaryAdminKey()).thenReturn("test-admin-key");

        var client = new KakaoDisconnectClient(properties);
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(client, "client", builder.build());

        String unlinkUrl = "https://kapi.kakao.com/v1/user/unlink";
        var form = new LinkedMultiValueMap<String, String>();
        form.add("target_id_type", "user_id");
        form.add("target_id", "123");

        server.expect(requestTo(unlinkUrl))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        server.expect(requestTo(unlinkUrl))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(
                        withBadRequest().contentType(MediaType.APPLICATION_JSON).body("""
                            {"code":-101,"msg":"NotRegisteredUserException"}
                            """));

        var transaction = new TransactionTemplate(mock(PlatformTransactionManager.class));
        var first = new WithdrawalProcessor(members, guards, attempts, client, clock, transaction);

        assertThrows(ResourceAccessException.class, () -> first.process(1L));

        Instant retryAt = now.plusSeconds(60);
        assertThat(guard.getUnlinkedAt()).isNull();
        assertThat(guard.getCompletedAt()).isNull();
        assertThat(guard.getNextRetryAt()).isEqualTo(retryAt);
        verify(members, never()).deleteWithdrawnMember(eq(1L), any());

        var retryClock = Clock.fixed(retryAt, ZoneOffset.UTC);
        var later = new WithdrawalProcessor(members, guards, attempts, client, retryClock, transaction);
        when(guards.pending(retryAt, PageRequest.of(0, 100))).thenReturn(List.of(1L));

        later.retry();

        server.verify();
        verify(members, times(1)).deleteWithdrawnMember(eq(1L), any());
        assertThat(guard.getUnlinkedAt()).isEqualTo(retryAt);
        assertThat(guard.getCompletedAt()).isEqualTo(retryAt);
        assertThat(guard.getMemberId()).isNull();
        assertThat(guard.getNextRetryAt()).isNull();
    }
    /**
     * 여러 회원의 탈퇴를 재처리할 때 한 회원의 처리에 실패해도
     * 다음 회원의 탈퇴 처리는 정상적으로 진행한다.
     */
    @Test
    void 한_회원의_재처리가_실패해도_다음_회원을_처리한다() {

        // given
        var secondGuard = WithdrawalGuard.request(2L, new byte[32], now);

        when(guards.pending(now, PageRequest.of(0, 100))).thenReturn(List.of(1L, 2L));

        when(members.lockForSessionChange(2L)).thenReturn(true);

        when(members.findWithdrawalSubject(2L)).thenReturn(Optional.of("456"));

        when(guards.findByMemberIdForUpdate(2L)).thenReturn(Optional.of(secondGuard));

        // 첫 번째 회원만 카카오 연결 해제 실패
        doThrow(new IllegalStateException("카카오 연결 해제 실패")).when(kakao).unlink("123");

        // when
        processor.retry();

        // then

        // 첫 번째 회원은 재시도 대상으로 유지한다.
        verify(kakao).unlink("123");

        verify(members, never()).deleteWithdrawnMember(eq(1L), any());

        assertThat(guard.getCompletedAt()).isNull();

        assertThat(guard.getRetryCount()).isOne();

        assertThat(guard.getNextRetryAt()).isEqualTo(now.plusSeconds(60));

        // 두 번째 회원은 정상적으로 탈퇴를 완료한다.
        verify(kakao).unlink("456");

        verify(members).deleteWithdrawnMember(2L, now);

        assertThat(secondGuard.getUnlinkedAt()).isEqualTo(now);

        assertThat(secondGuard.getCompletedAt()).isEqualTo(now);

        assertThat(secondGuard.getMemberId()).isNull();

        assertThat(secondGuard.getNextRetryAt()).isNull();
    }
}
