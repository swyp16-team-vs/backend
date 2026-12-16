package com.swyp.vs.auth.controller;

import static com.swyp.vs.auth.exception.AuthErrorCode.*;
import static com.swyp.vs.auth.service.cookies.AuthCookies.cookie;

import com.swyp.vs.auth.service.WithdrawalProcessor;
import com.swyp.vs.auth.service.WithdrawalService;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class WithdrawalController {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalController.class);

    private final WithdrawalService withdrawals;
    private final WithdrawalProcessor processor;

    public record Confirmation(String confirmation) {}

    /**
     * 본인 인증과 Origin 검증을 거친 회원의 탈퇴 요청을 처리한다.
     * 접수 실패 시 사용자가 재시도할 수 있도록 한다.
     * 접수 이후 처리 실패 시 서버가 자동으로 재시도한다.
     */
    @DeleteMapping("/api/v1/members/me")
    public ResponseEntity<Void> withdraw(
            @LoginUser(requireOrigin = true) AuthenticatedMember member,
            @RequestBody(required = false) Confirmation body) {

        // 탈퇴 확인 문구 검증
        if (body == null || !"탈퇴".equals(body.confirmation())) {
            throw new BusinessException(MEMBER_WITHDRAWAL_CONFIRMATION_INVALID);
        }

        // 1. 탈퇴 접수 및 계정 사용 차단
        try {
            withdrawals.requestWithdrawal(member.memberId());

        } catch (BusinessException ex) {
            throw ex;

        } catch (RuntimeException ex) {
            log.error("탈퇴 접수 실패 cause={}", ex.getClass().getSimpleName());

            throw new BusinessException(MEMBER_WITHDRAWAL_UNAVAILABLE);
        }

        // 2. 카카오 연결 해제 및 회원 데이터 삭제
        try {
            processor.process(member.memberId());

        } catch (RuntimeException ex) {
            log.warn("탈퇴 후속 처리 실패 cause={}", ex.getClass().getSimpleName());

            // 탈퇴 접수는 완료됐으므로 서버에서 재시도한다.
            return withdrawalResponse(HttpStatus.ACCEPTED);
        }

        // 3. 탈퇴 완료
        return withdrawalResponse(HttpStatus.NO_CONTENT);
    }

    /**
     * 탈퇴 접수 이후에는 인증 쿠키와 가입 대기 쿠키를 만료한다.
     */
    private ResponseEntity<Void> withdrawalResponse(HttpStatus status) {
        return ResponseEntity.status(status)
                .header(
                        HttpHeaders.SET_COOKIE,
                        cookie("refresh_token", "", "/api/v1/auth", Duration.ZERO),
                        cookie("kakao_signup", "", "/", Duration.ZERO))
                .build();
    }
}
