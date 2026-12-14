package com.swyp.vs.auth.controller;

import com.swyp.vs.auth.service.UnlinkInbox;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkRequestValidator;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class KakaoUnlinkWebhookController {

    private static final Logger log = LoggerFactory.getLogger(
        KakaoUnlinkWebhookController.class);

    private final KakaoUnlinkRequestValidator validator;
    private final UnlinkInbox inbox;

    /**
     * 카카오 연결 해제 웹훅을 수신한다.
     * 어드민 키, 앱 ID, 카카오 회원번호, 연결 해제 유형을 검증한다.
     * 검증 실패 또는 처리 예외가 발생해도 빈 200 응답을 반환한다.
     */
    @PostMapping(
        path = "/api/v1/auth/kakao/unlink-webhook",
        consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> unlink(
        @RequestHeader(
            name = HttpHeaders.AUTHORIZATION,
            required = false)
        String authorization,
        @RequestParam(name = "app_id", required = false)
        String appId,
        @RequestParam(name = "user_id", required = false)
        String userId,
        @RequestParam(name = "referrer_type", required = false)
        String referrerType) {

        var result = validator.validate(
            authorization,
            appId,
            userId,
            referrerType);

        // 서버 설정 오류
        if (result == KakaoUnlinkRequestValidator.Result.CONFIGURATION_ERROR) {

            log.error("AUTH_KAKAO_UNLINK_CONFIGURATION_ERROR");

            return ResponseEntity.ok().build();
        }

        // 유효하지 않은 웹훅
        if (result != KakaoUnlinkRequestValidator.Result.VALID) {

            log.warn("AUTH_KAKAO_UNLINK_{}", result);

            return ResponseEntity.ok().build();
        }

        // 검증된 연결 해제 요청 접수
        try {
            inbox.receive(userId);

        } catch (RuntimeException e) {

            log.error(
                "AUTH_KAKAO_UNLINK_PROCESSING_FAILED cause={}",
                e.getClass().getSimpleName());
        }

        return ResponseEntity.ok().build();
    }
}

