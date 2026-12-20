package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.response.CreatePollResponse;
import com.swyp.vs.poll.dto.response.CreatePollResponse.RewardResponse;
import com.swyp.vs.poll.service.PollRegistrar.Registered;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 사연 등록. 순서는 멱등 확인, 입력 검증, 텍스트 검사, 쓰기 트랜잭션이다. 텍스트 검사가 외부 AI를 최대 10초 기다리므로 이 서비스에는 트랜잭션을 걸지 않는다.
 *
 * <p>같은 멱등 키의 요청이 동시에 오면 둘 다 AI 검사까지 간다. 쓰기 트랜잭션에서 회원 행 잠금으로 직렬화되어 늦은 쪽이 먼저 저장된 사연을 돌려받는다.
 * 이때 AI 검사는 2회로 집계되지만, 하루 상한은 넘지 않는다.
 */
@Service
@RequiredArgsConstructor
public class PollCreateService {

    private static final Logger log = LoggerFactory.getLogger(PollCreateService.class);
    private static final String KEY_FIELD = "Idempotency-Key";

    private final PollRegistrar registrar;
    private final ModerationQuery moderation;

    public Result create(long memberId, Long deviceId, String idempotencyKey, CreatePollRequest request) {
        validateKey(idempotencyKey);
        PollRegistrar.validateReasons(request);
        // 다른 회원의 키와 겹쳐도 남의 사연이 새지 않게 회원별로 나눈다.
        String storedKey = memberId + ":" + idempotencyKey;
        byte[] requestHash = hash(request);
        StoryText story = new StoryText(request.title(), request.optionA(), request.optionB(), request.body());
        List<String> reasonBodies =
                request.reasonOptions().stream().map(ReasonOptionInput::body).toList();

        Optional<Registered> replay = registrar.findReplay(storedKey, requestHash);
        if (replay.isPresent()) {
            return replayed(replay.get(), story, reasonBodies);
        }

        RegistrationCheck check;
        try {
            registrar.checkDailyLimit(memberId);
            check = moderation.checkForRegistration(memberId, story, reasonBodies);
        } catch (BusinessException rejection) {
            // 첫 조회 뒤에 같은 요청이 먼저 저장됐으면 거절하지 않고 그 사연을 돌려준다.
            return registrar
                    .findReplay(storedKey, requestHash)
                    .map(registered -> replayed(registered, story, reasonBodies))
                    .orElseThrow(() -> rejection);
        }
        try {
            Registered registered =
                    registrar.register(memberId, deviceId, storedKey, requestHash, request, check.reviewReason());
            return registered.replayed()
                    ? replayed(registered, story, reasonBodies)
                    : new Result(
                            CreatePollResponse.from(
                                    registered.poll(),
                                    registered.aiVerdictStatus(),
                                    check.privacyWarning(),
                                    new RewardResponse(
                                            registered.reward().earnedPoints(),
                                            registered.reward().levelUp(),
                                            registered.reward().unlockedBadges())),
                            false);
        } catch (DataIntegrityViolationException exception) {
            // 잠금 아래에서 확인하므로 거의 오지 않는 경로다. 같은 키가 방금 저장됐으면 그 사연을 돌려준다.
            log.warn("poll registration conflict");
            return registrar
                    .findReplay(storedKey, requestHash)
                    .map(registered -> replayed(registered, story, reasonBodies))
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.COMMON_REQUEST_IN_PROGRESS));
        }
    }

    private Result replayed(Registered registered, StoryText story, List<String> reasonBodies) {
        // 개인정보 경고는 저장하지 않으므로 같은 본문에서 로컬 검사로 다시 계산한다.
        return new Result(
                CreatePollResponse.from(
                        registered.poll(),
                        registered.aiVerdictStatus(),
                        moderation.hasPrivacyPattern(story, reasonBodies),
                        null),
                true);
    }

    private static void validateKey(String idempotencyKey) {
        try {
            UUID.fromString(idempotencyKey);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError(KEY_FIELD, "UUID 형식이어야 합니다.")));
        }
    }

    /** 필드 사이에 줄바꿈이 올 수 있어 길이를 함께 넣어 경계를 구분한다. */
    private static byte[] hash(CreatePollRequest request) {
        StringBuilder canonical = new StringBuilder();
        append(canonical, request.title());
        append(canonical, request.category().name());
        append(canonical, request.judgeType().name());
        append(canonical, request.duration().name());
        append(canonical, request.optionA());
        append(canonical, request.optionB());
        append(canonical, request.body());
        for (ReasonOptionInput input : request.reasonOptions()) {
            append(canonical, input.side().name());
            append(canonical, input.body());
            append(canonical, Boolean.toString(input.edited()));
        }
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void append(StringBuilder canonical, String value) {
        canonical.append(value.length()).append(':').append(value).append(';');
    }

    /** @param replayed 같은 멱등 키의 재전송이라 기존 사연을 돌려준 경우 (reward는 null) */
    public record Result(CreatePollResponse response, boolean replayed) {}
}
