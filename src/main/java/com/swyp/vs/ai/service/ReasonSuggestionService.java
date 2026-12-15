package com.swyp.vs.ai.service;

import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.domain.JudgeType;
import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest;
import com.swyp.vs.ai.dto.response.ReasonSuggestionResponse;
import com.swyp.vs.ai.dto.response.ReasonSuggestionResponse.Reason;
import com.swyp.vs.ai.exception.AiErrorCode;
import com.swyp.vs.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** 이유 선택지 생성. 외부 호출 동안 트랜잭션을 잡지 않도록 이 서비스에는 트랜잭션을 걸지 않는다. */
@Service
@RequiredArgsConstructor
public class ReasonSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(ReasonSuggestionService.class);

    private final AiCallService calls;
    private final AiTextClient client;
    private final ObjectMapper objectMapper;

    /** 같은 입력의 직전 전체 생성 결과가 있으면 재사용하고, 그 외에는 일일 한도를 확인한 뒤 새로 생성해 이유 목록과 남은 횟수를 반환한다. */
    public ReasonSuggestionResponse suggest(long memberId, ReasonSuggestionRequest request) {
        byte[] inputHash = request.scope() == ReasonScope.ALL ? hash(request) : null;
        if (inputHash != null) {
            var reused = calls.findReusableResult(memberId, inputHash);
            if (reused.isPresent()) {
                return new ReasonSuggestionResponse(
                        objectMapper.readValue(reused.get(), Generated.class).reasonOptions(),
                        calls.remainingToday(memberId));
            }
        }

        ReasonCallSlot slot = calls.reserveReason(memberId, inputHash);
        try {
            List<Reason> reasons = generate(request);
            calls.succeed(slot.callId(), objectMapper.writeValueAsString(new Generated(reasons)));
            return new ReasonSuggestionResponse(reasons, slot.remainingToday());
        } catch (AiCallException exception) {
            calls.fail(slot.callId());
            // 사유 문자열에는 요청과 응답 본문이 없다.
            log.warn("reason suggestion failed: {}", exception.getMessage());
            throw new BusinessException(AiErrorCode.AI_GENERATION_FAILED);
        } catch (RuntimeException exception) {
            calls.fail(slot.callId());
            throw exception;
        }
    }

    /** AI에 이유 생성을 요청하고, 응답을 검증한 뒤 문구의 앞뒤 공백을 제거해 이유 목록을 반환한다. */
    private List<Reason> generate(ReasonSuggestionRequest request) {
        String json = client.generateJson(ReasonPrompts.of(request, objectMapper));
        Generated generated;
        try {
            generated = objectMapper.readValue(json, Generated.class);
        } catch (JacksonException exception) {
            throw new AiCallException("invalid format", false);
        }
        if (generated == null || generated.reasonOptions() == null || !isValid(request, generated.reasonOptions())) {
            throw new AiCallException("invalid format", false);
        }
        return generated.reasonOptions().stream()
                .map(reason -> new Reason(reason.side(), reason.body().strip()))
                .toList();
    }

    /** AI가 생성한 이유의 문구와 쪽별 개수를 검증하고, 한 항목 재생성에서는 같은 쪽의 기존 문구와 중복되는지도 확인한다. */
    private static boolean isValid(ReasonSuggestionRequest request, List<Reason> reasons) {
        boolean everyBodyValid = reasons.stream().allMatch(reason -> {
            if (reason == null || reason.side() == null || reason.body() == null) {
                return false;
            }
            String body = reason.body().strip();
            return !body.isEmpty() && body.codePointCount(0, body.length()) <= 100;
        });
        if (!everyBodyValid) {
            return false;
        }

        Map<Side, Long> counts = reasons.stream().collect(Collectors.groupingBy(Reason::side, Collectors.counting()));
        if (request.scope() == ReasonScope.ITEM) {
            Set<String> existing = request.existingReasonOptions().stream()
                    .filter(option -> option.side() == request.side())
                    .map(option -> normalize(option.body()))
                    .collect(Collectors.toSet());
            return counts.equals(Map.of(request.side(), 1L))
                    && !existing.contains(normalize(reasons.getFirst().body()));
        }
        return request.judgeType() == JudgeType.BINARY
                ? counts.equals(Map.of(Side.A, 3L, Side.B, 3L))
                : counts.equals(Map.of(Side.COMMON, 6L));
    }

    /** 전체 생성 결과를 재사용할 수 있는지 확인하기 위해 요청 입력의 SHA-256 해시를 만든다. */
    private static byte[] hash(ReasonSuggestionRequest request) {
        // 정규화한 값에는 줄바꿈이 남지 않아 구분자로 쓸 수 있다.
        String joined = Stream.of(
                        request.title(),
                        request.judgeType().name(),
                        request.optionA(),
                        request.optionB(),
                        request.body())
                .map(ReasonSuggestionService::normalize)
                .collect(Collectors.joining("\n"));
        try {
            return MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String normalize(String value) {
        return value.replaceAll("(?U)\\s+", " ").strip();
    }

    private record Generated(List<Reason> reasonOptions) {}
}
