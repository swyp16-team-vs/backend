package com.swyp.vs.poll.service;

import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.JudgeType;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** AI 판결 비동기 생성. 자동 시도는 재시도 대상 실패에 한해 한 번 더 호출한다. */
@Component
public class AiVerdictGenerator {

    private static final Logger log = LoggerFactory.getLogger(AiVerdictGenerator.class);
    private static final int ANY_ATTEMPT = -1;

    private final AiVerdictService verdicts;
    private final AiTextClient client;
    private final ObjectMapper objectMapper;
    private final Duration retryDelay;

    public AiVerdictGenerator(
            AiVerdictService verdicts,
            AiTextClient client,
            ObjectMapper objectMapper,
            @Value("${vs.ai.verdict-retry-delay:PT3S}") Duration retryDelay) {
        this.verdicts = verdicts;
        this.client = client;
        this.objectMapper = objectMapper;
        this.retryDelay = retryDelay;
    }

    @Async
    @TransactionalEventListener
    public void on(AiVerdictRequested event) {
        generate(event.pollId(), ANY_ATTEMPT);
    }

    /** 이벤트로 시작하는 생성. 시도 번호를 따로 고정하지 않는다. */
    public void generate(long pollId) {
        generate(pollId, ANY_ATTEMPT);
    }

    /** 선점한 시도 번호가 현재 시도와 같을 때만 생성한다. 그 사이 다른 작업이 재선점했으면 건너뛴다. */
    public void generate(long pollId, int claimedAttempt) {
        verdicts.findPending(pollId)
                .filter(job -> claimedAttempt == ANY_ATTEMPT || job.attempt() == claimedAttempt)
                .ifPresent(job -> attempt(job, !job.manual()));
    }

    /**
     * AI 판결을 요청하고 성공하면 결과를 저장한다.
     * 재시도가 허용된 오류는 다음 시도 번호를 확보한 뒤 한 번 더 호출한다.
     * 재시도할 수 없거나 재시도도 실패하면 해당 시도를 FAILED로 처리한다.
     */
    private void attempt(VerdictJob job, boolean retryAllowed) {
        try {
            Verdict verdict = call(job);
            verdicts.complete(job, verdict.decisionValue(), verdict.body(), client.model(), VerdictPrompts.VERSION);
        } catch (AiCallException exception) {
            // 사유 문자열에는 요청과 응답 본문이 없다.
            log.warn("ai verdict failed: pollId={}, reason={}", job.pollId(), exception.getMessage());
            if (retryAllowed && exception.isRetryable() && pause() && verdicts.startNextAttempt(job)) {
                attempt(job.nextAttempt(), false);
            } else {
                verdicts.fail(job);
            }
        }
    }

    /** 장애가 이어질 때 바로 다시 부르지 않도록 잠시 쉰다. 중단되면 false. */
    private boolean pause() {
        try {
            Thread.sleep(retryDelay);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * AI에 판결을 요청하고 판결값과 요약을 검증한다.
     * JSON이나 응답 형식이 잘못되면 재시도 불가 오류로 처리한다.
     */
    private Verdict call(VerdictJob job) {
        String json = client.generateJson(VerdictPrompts.of(job, objectMapper));
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode decision = root.path("decision");
            List<String> lines = root.path("summary")
                    .valueStream()
                    .filter(JsonNode::isString)
                    .map(line -> line.stringValue().strip())
                    .filter(line -> !line.isEmpty())
                    .toList();
            if (lines.size() < 2
                    || lines.size() > 3
                    || lines.size() != root.path("summary").size()) {
                throw invalidFormat();
            }
            return new Verdict(decisionValue(job.judgeType(), decision), String.join("\n", lines));
        } catch (JacksonException exception) {
            throw invalidFormat();
        }
    }

    /**
     * AI 판결값을 0~10 정수로 변환한다.
     * 양자택일은 A=10, B=0으로 변환하고, 정도형은 0~10 점수를 그대로 사용한다.
     */
    private static int decisionValue(JudgeType judgeType, JsonNode decision) {
        if (judgeType == JudgeType.BINARY) {
            if (decision.isString() && "A".equals(decision.stringValue())) {
                return 10;
            }
            if (decision.isString() && "B".equals(decision.stringValue())) {
                return 0;
            }
        } else if (decision.isIntegralNumber() && decision.intValue() >= 0 && decision.intValue() <= 10) {
            return decision.intValue();
        }
        throw invalidFormat();
    }

    private static AiCallException invalidFormat() {
        return new AiCallException("invalid format", false);
    }

    private record Verdict(int decisionValue, String body) {}
}
