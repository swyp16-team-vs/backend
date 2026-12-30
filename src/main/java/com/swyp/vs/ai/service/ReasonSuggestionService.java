package com.swyp.vs.ai.service;

import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiTextClient;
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

/** 이유 선택지와 첫 제목 생성. 외부 호출 동안 트랜잭션을 잡지 않도록 이 서비스에는 트랜잭션을 걸지 않는다. */
@Service
@RequiredArgsConstructor
public class ReasonSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(ReasonSuggestionService.class);

    private final AiCallService calls;
    private final AiTextClient client;
    private final ObjectMapper objectMapper;

    /** 같은 입력의 직전 전체 생성 결과가 있으면 재사용하고, 그 외에는 일일 한도를 확인한 뒤 새로 생성해 제목(첫 생성만), 이유 목록과 남은 횟수를 반환한다. */
    public ReasonSuggestionResponse suggest(long memberId, ReasonSuggestionRequest request) {
        byte[] inputHash = request.scope() == ReasonScope.ALL ? hash(request) : null;
        if (inputHash != null) {
            var reused = calls.findReusableResult(memberId, inputHash);
            if (reused.isPresent()) {
                Generated generated = objectMapper.readValue(reused.get(), Generated.class);
                return new ReasonSuggestionResponse(
                        generated.title(), generated.reasonOptions(), calls.remainingToday(memberId));
            }
        }

        ReasonCallSlot slot = calls.reserveReason(memberId, inputHash);
        try {
            Generated generated = generate(request);
            calls.succeed(slot.callId(), objectMapper.writeValueAsString(generated));
            return new ReasonSuggestionResponse(generated.title(), generated.reasonOptions(), slot.remainingToday());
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

    /** AI에 생성을 요청하고, 응답을 검증한 뒤 문구의 앞뒤 공백을 제거해 반환한다. 제목은 요청했을 때만 담는다. */
    private Generated generate(ReasonSuggestionRequest request) {
        String json = client.generateJson(ReasonPrompts.of(request, objectMapper));
        Generated generated;
        try {
            generated = objectMapper.readValue(json, Generated.class);
        } catch (JacksonException exception) {
            throw new AiCallException("invalid format", false);
        }
        if (generated == null
                || generated.reasonOptions() == null
                || !isValid(request, generated.reasonOptions())
                || (request.needsTitle() && !isValidTitle(generated.title()))) {
            throw new AiCallException("invalid format", false);
        }
        return new Generated(
                request.needsTitle() ? normalizeTitle(generated.title()) : null,
                generated.reasonOptions().stream()
                        .map(reason -> new Reason(reason.side(), reason.body().strip()))
                        .toList());
    }

    /** AI가 가끔 다른 문자권의 물음표를 써서 일반 물음표로 바꾼다. */
    private static String normalizeTitle(String title) {
        return title.strip().replaceAll("[\\u061F\\uFF1F]", "?");
    }

    /** 등록할 수 있는 길이인지만 본다. 질문형이 아니어도 글쓴이가 고칠 수 있어 실패시키지 않는다. */
    private static boolean isValidTitle(String title) {
        if (title == null) {
            return false;
        }
        String stripped = title.strip();
        int length = stripped.codePointCount(0, stripped.length());
        return length >= 2 && length <= 100;
    }

    /** AI가 생성한 이유의 문구와 쪽별 개수를 검증하고, 한 항목 재생성에서는 같은 쪽의 기존 문구와 중복되는지도 확인한다. */
    private static boolean isValid(ReasonSuggestionRequest request, List<Reason> reasons) {
        boolean everyBodyValid = reasons.stream().allMatch(reason -> {
            if (reason == null || reason.side() == null || reason.body() == null) {
                return false;
            }
            String body = reason.body().strip();
            // 프롬프트는 40자 이내로 요청하지만, 조금 넘었다고 실패시키지 않도록 저장 상한으로만 거른다.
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
        return counts.equals(Map.of(Side.A, 3L, Side.B, 3L));
    }

    /** 전체 생성 결과를 재사용할 수 있는지 확인하기 위해 프롬프트 버전과 요청 입력의 SHA-256 해시를 만든다. */
    private static byte[] hash(ReasonSuggestionRequest request) {
        // 정규화한 값에는 줄바꿈이 남지 않아 구분자로 쓸 수 있다.
        String joined = Stream.of(
                        ReasonPrompts.VERSION,
                        request.title() == null ? "" : request.title(),
                        request.category() == null ? "" : request.category().name(),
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

    private record Generated(String title, List<Reason> reasonOptions) {}
}
