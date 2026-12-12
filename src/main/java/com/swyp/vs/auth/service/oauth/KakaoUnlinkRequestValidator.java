package com.swyp.vs.auth.service.oauth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class KakaoUnlinkRequestValidator {
    private static final String AUTH_PREFIX = "KakaoAK ";
    private static final Pattern USER_ID = Pattern.compile("[0-9]{1,191}");

    private static final Set<String> REFERRER_TYPES = Set.of(
            "ACCOUNT_DELETE", "FORCED_ACCOUNT_DELETE", "UNLINK_FROM_ADMIN", "UNLINK_FROM_APPS", "INCOMPLETE_SIGN_UP");

    private final String expectedAppId;
    private final byte[] expectedAuthorization;

    /**
     * 현재 배포 환경의 카카오 앱 ID와 대표 어드민 키를 읽는다.
     * 어드민 키가 비어 있으면 모든 연결 해제 요청을 검증 실패로 처리한다.
     */
    public KakaoUnlinkRequestValidator(
            @Value("${auth.kakao.app-id:}") String appId,
            @Value("${auth.kakao.primary-admin-key:}") String primaryAdminKey) {
        this.expectedAppId = appId;
        this.expectedAuthorization = primaryAdminKey.isBlank()
                ? new byte[0]
                : (AUTH_PREFIX + primaryAdminKey).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 요청의 앱 ID, 카카오 회원번호, 연결 해제 경로와 인증 헤더를 검증한다.
     */
    public Result validate(String authorization, String appId, String userId, String referrerType) {
        if (expectedAppId.isBlank() || expectedAuthorization.length == 0) {
            return Result.CONFIGURATION_ERROR;
        }
        if (authorization == null
                || !MessageDigest.isEqual(expectedAuthorization, authorization.getBytes(StandardCharsets.UTF_8))) {
            return Result.INVALID_AUTHORIZATION;
        }
        if (!expectedAppId.equals(appId)) {
            return Result.INVALID_APP_ID;
        }
        if (userId == null || !USER_ID.matcher(userId).matches()) {
            return Result.INVALID_USER_ID;
        }
        if (referrerType == null || !REFERRER_TYPES.contains(referrerType)) {
            return Result.INVALID_REFERRER_TYPE;
        }
        return Result.VALID;
    }

    public enum Result {
        VALID,
        CONFIGURATION_ERROR,
        INVALID_AUTHORIZATION,
        INVALID_APP_ID,
        INVALID_USER_ID,
        INVALID_REFERRER_TYPE
    }
}
