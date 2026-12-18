package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AiVerdictGeneratorTest {

    private static final String BINARY_A = "{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}";

    @Autowired
    private AiVerdictGenerator generator;

    @Autowired
    private PollRepository polls;

    @Autowired
    private AiVerdictRepository verdicts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiTextClient client;

    private Long pollId;

    @AfterEach
    void deletePoll() {
        jdbc.update("delete from ai_verdict where poll_id = ?", pollId);
        jdbc.update("delete from poll where id = ?", pollId);
    }

    @Test
    void 성공하면_판결과_모델을_저장한다() {
        createPendingVerdict(JudgeType.BINARY);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);

        generator.generate(pollId);

        assertThat(row())
                .containsEntry("status", "READY")
                .containsEntry("decision_value", 10)
                .containsEntry("body", "첫 줄\n둘째 줄")
                .containsEntry("model", "test-model")
                .containsEntry("prompt_version", "verdict-v2");
    }

    @Test
    void 판결_입력에는_재생성_조건만_담고_이유_선택지는_넣지_않는다() {
        createPendingVerdict(JudgeType.BINARY);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);

        generator.generate(pollId);

        ArgumentCaptor<AiPrompt> prompt = ArgumentCaptor.forClass(AiPrompt.class);
        verify(client).generateJson(prompt.capture());
        JsonNode input = objectMapper.readTree(prompt.getValue().input());
        assertThat(input.propertyNames()).containsExactly("title", "judgeType", "optionA", "optionB", "description");
    }

    @Test
    void 재시도_대상_실패는_한_번_더_호출한다() {
        createPendingVerdict(JudgeType.SCALE);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any()))
                .thenThrow(new AiCallException("http 500", true))
                .thenReturn("{\"decision\":7,\"summary\":[\"첫 줄\",\"둘째 줄\"]}");

        generator.generate(pollId);

        assertThat(row())
                .containsEntry("status", "READY")
                .containsEntry("decision_value", 7)
                .containsEntry("attempt_count", 2);
    }

    @Test
    void 재시도도_실패하면_FAILED로_남긴다() {
        createPendingVerdict(JudgeType.BINARY);
        when(client.generateJson(any())).thenThrow(new AiCallException("timeout", true));

        generator.generate(pollId);

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempt_count", 2);
        verify(client, times(2)).generateJson(any());
    }

    @Test
    void 형식이_다르면_재시도하지_않고_FAILED() {
        createPendingVerdict(JudgeType.BINARY);
        when(client.generateJson(any())).thenReturn("{\"decision\":\"A\",\"summary\":[\"한 줄\"]}");

        generator.generate(pollId);

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempt_count", 1);
    }

    @Test
    void 생성_중에_새_시도가_시작되면_늦은_결과를_버린다() {
        createPendingVerdict(JudgeType.BINARY);
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenAnswer(invocation -> {
            jdbc.update("update ai_verdict set attempt_count = 2 where poll_id = ?", pollId);
            return BINARY_A;
        });

        generator.generate(pollId);

        assertThat(row()).containsEntry("status", "PENDING").containsEntry("decision_value", null);
    }

    @Test
    void 커밋_뒤_이벤트로_비동기_생성한다() throws Exception {
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);

        transactions.executeWithoutResult(status -> {
            createPendingVerdict(JudgeType.BINARY);
            events.publishEvent(new AiVerdictRequested(pollId));
        });

        Instant deadline = Instant.now().plusSeconds(5);
        while (!"READY".equals(row().get("status")) && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
        }
        assertThat(row()).containsEntry("status", "READY");
    }

    private void createPendingVerdict(JudgeType judgeType) {
        transactions.executeWithoutResult(status -> {
            Instant now = Instant.now();
            Poll poll = polls.save(Poll.create(
                    null, null, "점심 메뉴", Category.DAILY, judgeType, "짜장면", "짬뽕", "", PollDuration.HOURS_24, now));
            verdicts.save(AiVerdict.pending(poll, now));
            pollId = poll.getId();
        });
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from ai_verdict where poll_id = ?", pollId);
    }
}
