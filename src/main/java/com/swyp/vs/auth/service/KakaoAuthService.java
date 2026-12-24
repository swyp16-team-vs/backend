package com.swyp.vs.auth.service;

import static com.swyp.vs.auth.exception.AuthErrorCode.*;

import com.swyp.vs.auth.FirstVoteCredit;
import com.swyp.vs.auth.config.AuthProperties;
import com.swyp.vs.auth.config.KakaoAuthProperties;
import com.swyp.vs.auth.domain.OauthLoginAttempt;
import com.swyp.vs.auth.dto.request.KakaoSignupRequest;
import com.swyp.vs.auth.dto.response.KakaoSignupResponse;
import com.swyp.vs.auth.exception.AuthErrorCode;
import com.swyp.vs.auth.repository.OauthLoginAttemptRepository;
import com.swyp.vs.auth.service.cookies.RefreshTokenService;
import com.swyp.vs.auth.service.jwt.JwtAccessTokenIssuer;
import com.swyp.vs.auth.service.oauth.KakaoClient;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.MemberQuery;
import com.swyp.vs.reward.AttendanceRecorder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class KakaoAuthService {

    // returnTo 허용목록(서비스 내부 경로인지 확인)
    private static final Logger log = LoggerFactory.getLogger(KakaoAuthService.class);
    private static final Pattern RETURN_PATH = Pattern.compile("/|/polls(?:/new|/[A-Za-z0-9_-]+/result)?");
    private static final Pattern OPAQUE_TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int DEFAULT_PROFILE_IMAGE = 1;
    private static final int MAX_PROFILE_IMAGE = 9;
    private final OauthLoginAttemptRepository attempts;
    private final VisitorDevices visitors;
    private final RefreshTokenService refreshTokens;
    private final MemberQuery members;
    private final KakaoClient kakao;
    private final JwtAccessTokenIssuer accessTokens;
    private final KakaoAuthProperties kakaoProperties;
    private final AuthProperties settings;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final WithdrawalService withdrawals;
    private final WithdrawalProcessor processor;
    private final ObjectProvider<FirstVoteCredit> firstVoteCredit;
    private final AttendanceRecorder attendances;

    /**
     * returnTo, firstVote 여부를 검증한다.
     * 유효한 visitor_id 는 재사용하고, 카카오 인증 시도를 저장(state)
     * 사용자를 카카오 로그인화면으로 보내는 인가 URL을 반환한다.
     */
    public URI start(String returnTo, String firstVoteFlag, String visitorId) {
        String path = returnTo == null ? "/" : returnTo;
        // 잘못된 returnTo 주소 오류
        if (!RETURN_PATH.matcher(path).matches()) {
            throw rejected(AUTH_INVALID_RETURN_PATH);
        }
        // fromFirstVote 값이 부정확함 오류
        if (firstVoteFlag != null && !"true".equals(firstVoteFlag) && !"false".equals(firstVoteFlag)) {
            throw rejected(AUTH_INVALID_FIRST_VOTE_POPUP_FLAG);
        }

        // 응답 쿠키에 사용한 값으로 로그인 시도를 묶는다.
        String state = newToken();
        // 카카오 URI
        URI location = kakao.authorizationUri(state);
        Instant now = clock.instant();

        // 카카오 인증시도를 트랜잭션 안에서 저장(state, visitor_id, returnTo, firstVote, 만료시각 기록)
        transaction.executeWithoutResult(status -> {
            int inserted = attempts.insertAttempt(
                    stateHash(state),
                    digest(visitorId),
                    path,
                    "true".equals(firstVoteFlag),
                    now.plus(kakaoProperties.stateTtl()));
            if (inserted != 1) {
                throw rejected(AUTH_TEMPORARILY_UNAVAILABLE);
            }
        });

        return location;
    }

    /**
     * 카카오 콜백 파라미터를 검증, state 소비 처리한다.
     * 신규 가입자는 kakao_signup 쿠키와 함께 signup 화면으로, 기존 회원은 refresh token을 발급하여 returnTo 경로로 보낸다.
     */
    public CallbackResult callback(String state, String code, String error, String visitorId) {
        if (!isToken(state) || !VisitorDevices.isValid(visitorId)) {
            throw rejected(AUTH_INVALID_STATE);
        }

        boolean hasCode = code != null;
        boolean hasError = error != null;
        if (hasCode == hasError || (hasCode ? code.isBlank() : error.isBlank())) {
            throw rejected(AUTH_INVALID_CALLBACK);
        }

        // visitor_id 암호화
        String hash = stateHash(state);
        byte[] visitorDigest = digest(visitorId);

        // state 소비 -> state_consumed_at 기록 -> 저장된 returnTo 반환
        String returnTo = transaction.execute(status -> {
            if (attempts.consumeState(hash, visitorDigest, clock.instant()) != 1) {
                throw rejected(AUTH_INVALID_STATE);
            }
            return attempts.findById(hash).orElseThrow().getReturnTo();
        });

        // 오류가 있는 경우
        if (hasError) {
            if ("access_denied".equals(error)) {
                String path = "/polls/new".equals(returnTo) ? returnTo : "/login";
                return CallbackResult.error(path, AUTH_KAKAO_CANCELLED);
            }
            return CallbackResult.error("/login", AUTH_KAKAO_FAILED);
        }

        // code 로 사용자 정보 id를 조회
        String subject = kakao.exchangeCodeForSubject(code);

        // 웹훅으로 연결 해제가 확인된 기존 회원의 정리를 완료한다.
        members.findByKakaoSubject(subject).ifPresent(account -> processor.finishConfirmed(account.id()));

        // 신규 사용자는 가입 화면으로 보내고
        // 기존 회원은 로그인 처리한다.
        var pendingLink = new AtomicReference<PendingLink>();
        CallbackResult result = transaction.execute(status -> {
            Instant now = clock.instant();
            var member = members.findByKakaoSubject(subject);

            // 신규 회원
            if (member.isEmpty()) {
                String signupToken = newToken();
                if (attempts.issueSignupToken(hash, subject, digest(signupToken), now.plus(settings.signupTtl()))
                        != 1) {
                    throw rejected(AUTH_TEMPORARILY_UNAVAILABLE);
                }
                return new CallbackResult("/signup/kakao", "kakao_signup", signupToken, settings.signupTtl());
            }

            // 기존 회원
            long memberId = member.get().id();
            long deviceId = visitors.findOrCreate(visitorId);
            String refreshToken = refreshTokens.issueInitial(memberId, deviceId, now);
            pendingLink.set(new PendingLink(memberId, deviceId, now));
            return new CallbackResult(returnTo, "refresh_token", refreshToken, settings.refreshTtl());
        });
        linkFirstVote(pendingLink.get());
        return result;
    }

    /**
     *  kakao_signup 토큰과 visitor_id 를 검증하고 kakao_signup 을 소비 처리한다.
     *  access, refresh token 을 발급하고 비회원 첫판결은 회원 계정에 연결한다.
     */
    private static final int MAX_SIGNUP_NICKNAME_ATTEMPTS = 2;

    public SignupResult signup(String signupToken, String visitorId, KakaoSignupRequest request) {
        if (!isToken(signupToken) || !VisitorDevices.isValid(visitorId)) {
            throw rejected(AUTH_SIGNUP_SESSION_INVALID);
        }

        byte[] signupDigest = digest(signupToken);
        byte[] visitorDigest = digest(visitorId);

        for (int attempt = 0; attempt < MAX_SIGNUP_NICKNAME_ATTEMPTS; attempt++) {
            // 아직 최종 가입 트랜잭션을 열지 않은 상태
            String nickname = members.findSignupNicknameCandidate()
                    .orElseThrow(() -> rejected(AUTH_SIGNUP_TEMPORARILY_UNAVAILABLE));

            var pendingLink = new AtomicReference<PendingLink>();

            try {
                // 최종 가입 트랜잭션 시작
                SignupResult result = transaction.execute(status -> {
                    // 가입 트랜잭션의 첫 DB 작업
                    if (!members.lockAndCheckSignupNickname(nickname)) {
                        // 콜백 종료시 guard 가 풀린다.
                        return null;
                    }
                    return completeSignup(signupDigest, visitorDigest, visitorId, request, nickname, pendingLink);
                });

                if (result != null) {
                    // transaction.execute() 가 반환되었으므로 -> 가입 커밋 이후이다.
                    linkFirstVote(pendingLink.get());
                    return result;
                }
            } catch (DataIntegrityViolationException exception) {
                // 가입 트랜잭션 실패. 기존 중복 가입 판정 보존.
                boolean accountExists =
                        Boolean.TRUE.equals(transaction.execute(status -> attempts.findBySignupTokenDigest(signupDigest)
                                .flatMap(attemptRow -> members.findByKakaoSubject(attemptRow.getKakaoSubject()))
                                .isPresent()));

                if (accountExists) {
                    throw rejected(AUTH_ACCOUNT_ALREADY_EXISTS);
                }
                throw rejected(AUTH_SIGNUP_TEMPORARILY_UNAVAILABLE);
            }
        }
        throw rejected(AUTH_SIGNUP_TEMPORARILY_UNAVAILABLE);
    }

    private SignupResult completeSignup(
            byte[] signupDigest,
            byte[] visitorDigest,
            String visitorId,
            KakaoSignupRequest request,
            String nickname,
            AtomicReference<PendingLink> pendingLink) {

        Instant now = clock.instant();

        if (attempts.consumeSignupToken(signupDigest, visitorDigest, now) != 1) {
            throw rejected(AUTH_SIGNUP_SESSION_INVALID);
        }

        OauthLoginAttempt attempt =
                attempts.findBySignupTokenDigest(signupDigest).orElseThrow(() -> rejected(AUTH_SIGNUP_SESSION_INVALID));

        Map<MemberQuery.AgreementType, String> versions = validateAgreements(request);
        int imgProfile = validateProfileImage(request.imgProfile());
        String subject = attempt.getKakaoSubject();

        if (members.findByKakaoSubject(subject).isPresent()) {
            throw rejected(AUTH_ACCOUNT_ALREADY_EXISTS);
        }

        long deviceId = visitors.findOrCreate(visitorId);
        boolean eligible = !withdrawals.bonusRestricted(subject, now);

        var member = members.registerKakaoMember(subject, deviceId, versions, now, eligible, imgProfile, nickname);

        attendances.attendOnSignup(member.id(), deviceId, eligible);
        String refreshToken = refreshTokens.issueInitial(member.id(), deviceId, now);
        String accessToken = accessTokens.issue(member.id(), deviceId, now);

        pendingLink.set(new PendingLink(member.id(), deviceId, now));

        var body = new KakaoSignupResponse(attempt.getReturnTo(), member.nickname(), accessToken);
        return new SignupResult(body, refreshToken, settings.refreshTtl());
    }

    private record PendingLink(long memberId, long deviceId, Instant loginCompletedAt) {}

    // 연결은 보너스일 뿐이라 실패해도 이미 커밋된 로그인을 되돌리지 않는다.
    private void linkFirstVote(PendingLink link) {
        if (link == null) {
            return;
        }
        try {
            firstVoteCredit.ifAvailable(
                    credit -> credit.linkEligibleVote(link.memberId(), link.deviceId(), link.loginCompletedAt()));
        } catch (RuntimeException e) {
            log.warn("first vote link failed", e);
        }
    }

    // 프로필 캐릭터는 선택 입력이며 보내지 않으면 기본 캐릭터를 쓴다.
    static int validateProfileImage(Integer imgProfile) {
        if (imgProfile == null) {
            return DEFAULT_PROFILE_IMAGE;
        }
        if (imgProfile < 1 || imgProfile > MAX_PROFILE_IMAGE) {
            throw rejected(AUTH_INVALID_SIGNUP_REQUEST);
        }
        return imgProfile;
    }

    // 가입 동의서가 명확한지 판별
    private Map<MemberQuery.AgreementType, String> validateAgreements(KakaoSignupRequest request) {
        if (request == null || request.agreements() == null) {
            throw rejected(AUTH_INVALID_SIGNUP_REQUEST);
        }

        var submitted =
                new EnumMap<MemberQuery.AgreementType, KakaoSignupRequest.Agreement>(MemberQuery.AgreementType.class);
        for (var agreement : request.agreements()) {
            if (agreement == null
                    || agreement.type() == null
                    || agreement.version() == null
                    || agreement.version().isBlank()
                    || agreement.agreed() == null) {
                throw rejected(AUTH_INVALID_SIGNUP_REQUEST);
            }

            MemberQuery.AgreementType type;
            try {
                type = MemberQuery.AgreementType.valueOf(agreement.type());
            } catch (IllegalArgumentException exception) {
                throw rejected(AUTH_INVALID_SIGNUP_REQUEST);
            }
            if (submitted.putIfAbsent(type, agreement) != null) {
                throw rejected(AUTH_INVALID_SIGNUP_REQUEST);
            }
        }

        var accepted = new EnumMap<MemberQuery.AgreementType, String>(MemberQuery.AgreementType.class);
        for (var type : MemberQuery.AgreementType.values()) {
            var agreement = submitted.get(type);
            if (agreement == null || !agreement.agreed()) {
                throw rejected(
                        switch (type) {
                            case MINIMUM_AGE -> AUTH_AGE_CONFIRMATION_REQUIRED;
                            case TERMS -> AUTH_TERMS_CONFIRMATION_REQUIRED;
                            case PRIVACY -> AUTH_PRIVACY_AGREEMENT_MISSING;
                        });
            }

            if (!agreement.version().equals(agreementVersion(type))) {
                throw rejected(AUTH_AGREEMENT_VERSION_MISMATCH);
            }
            accepted.put(type, agreement.version());
        }
        return accepted;
    }

    private String agreementVersion(MemberQuery.AgreementType type) {
        return switch (type) {
            case MINIMUM_AGE -> settings.agreements().minimumAge();
            case TERMS -> settings.agreements().terms();
            case PRIVACY -> settings.agreements().privacy();
        };
    }

    private static boolean isToken(String value) {
        return value != null && OPAQUE_TOKEN.matcher(value).matches();
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String stateHash(String state) {
        return HexFormat.of().formatHex(digest(state));
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static BusinessException rejected(AuthErrorCode code) {
        return new BusinessException(code);
    }

    public record CallbackResult(String returnTo, String cookieName, String cookieValue, Duration maxAge) {

        static CallbackResult error(String path, AuthErrorCode code) {
            return new CallbackResult(path + "?error=" + code.name(), null, null, null);
        }
    }

    public record SignupResult(KakaoSignupResponse body, String refreshToken, Duration refreshTtl) {}
}
