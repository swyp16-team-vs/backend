package com.swyp.vs.auth.controller;

import com.swyp.vs.auth.service.oauth.KakaoUnlinkRequestValidator;
import com.swyp.vs.auth.service.oauth.KakaoUnlinkService;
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
    private static final Logger log = LoggerFactory.getLogger(KakaoUnlinkWebhookController.class);

    private final KakaoUnlinkRequestValidator validator;
    private final KakaoUnlinkService unlinkService;

    /**
     * 카카오 앱과 대표 어드민 키를 검증하고 유효한 연결 해제 통지를 접수한다.
     * 검증 실패나 접수 오류가 발생해도 카카오에는 빈 200 응답을 반환한다.
     */
    @PostMapping(path = "/api/v1/auth/kakao/unlink-webhook", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> unlink(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(name = "app_id", required = false) String appId,
            @RequestParam(name = "user_id", required = false) String userId,
            @RequestParam(name = "referrer_type", required = false) String referrerType) {
        var result = validator.validate(authorization, appId, userId, referrerType);
        if (result == KakaoUnlinkRequestValidator.Result.CONFIGURATION_ERROR) {
            log.error("AUTH_KAKAO_UNLINK_CONFIGURATION_ERROR");
        } else if (result != KakaoUnlinkRequestValidator.Result.VALID) {
            log.warn("AUTH_KAKAO_UNLINK_{}", result);
        } else {
            try {
                unlinkService.accept(userId);
            } catch (DataAccessException | TransactionException e) {
                log.error(
                        "AUTH_KAKAO_UNLINK_DATABASE_FAILED cause={}",
                        e.getClass().getSimpleName());
            } catch (RuntimeException e) {
                log.error(
                        "AUTH_KAKAO_UNLINK_PROCESSING_FAILED cause={}",
                        e.getClass().getSimpleName());
            }
        }
        return ResponseEntity.ok().build();
    }
}
