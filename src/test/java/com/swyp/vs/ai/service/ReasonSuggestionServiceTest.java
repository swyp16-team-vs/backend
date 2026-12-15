package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.domain.JudgeType;
import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest;
import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest.ExistingReason;
import com.swyp.vs.ai.exception.AiErrorCode;
import com.swyp.vs.common.exception.BusinessException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReasonSuggestionServiceTest {

    private static final long ID = AiMemberFixture.ID;

    @Autowired
    private ReasonSuggestionService service;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private AiTextClient client;

    @BeforeEach
    void createMember() {
        AiMemberFixture.create(jdbc);
    }

    @AfterEach
    void deleteMember() {
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 입력이_직전과_같으면_AI를_호출하지_않고_횟수에_세지_않는다() {
        when(client.generateJson(any())).thenReturn(json("A", "A", "A", "B", "B", "B"));

        var first = service.suggest(ID, all("점심  메뉴"));
        var second = service.suggest(ID, all("점심 메뉴\n"));

        assertThat(second.reasonOptions()).isEqualTo(first.reasonOptions());
        assertThat(second.remainingToday()).isEqualTo(14);
        verify(client, times(1)).generateJson(any());
    }

    @Test
    void 입력이_바뀌면_다시_호출한다() {
        when(client.generateJson(any())).thenReturn(json("A", "A", "A", "B", "B", "B"));

        service.suggest(ID, all("점심 메뉴"));

        assertThat(service.suggest(ID, all("저녁 메뉴")).remainingToday()).isEqualTo(13);
    }

    @Test
    void 개수가_다르면_실패로_기록하고_횟수에_세지_않는다() {
        when(client.generateJson(any())).thenReturn(json("A", "B"));

        assertThatThrownBy(() -> service.suggest(ID, all("점심 메뉴")))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(AiErrorCode.AI_GENERATION_FAILED));
        assertThat(statuses()).containsExactly("FAILED");
    }

    @Test
    void 호출에_실패하면_FAILED로_기록한다() {
        when(client.generateJson(any())).thenThrow(new AiCallException("http 500", true));

        assertThatThrownBy(() -> service.suggest(ID, all("점심 메뉴"))).isInstanceOf(BusinessException.class);
        assertThat(statuses()).containsExactly("FAILED");
    }

    @Test
    void 항목_생성은_같은_쪽_문구와_겹치면_실패한다() {
        when(client.generateJson(any())).thenReturn("{\"reasonOptions\":[{\"side\":\"A\",\"body\":\"든든해요\"}]}");

        assertThatThrownBy(() -> service.suggest(ID, item("든든해요"))).isInstanceOf(BusinessException.class);
        assertThat(service.suggest(ID, item("맛있어요")).reasonOptions()).hasSize(1);
    }

    private static ReasonSuggestionRequest all(String title) {
        return new ReasonSuggestionRequest(title, JudgeType.BINARY, "짜장면", "짬뽕", null, null, null, null);
    }

    private static ReasonSuggestionRequest item(String existing) {
        return new ReasonSuggestionRequest(
                "점심 메뉴",
                JudgeType.BINARY,
                "짜장면",
                "짬뽕",
                null,
                ReasonScope.ITEM,
                Side.A,
                List.of(new ExistingReason(Side.A, existing)));
    }

    private static String json(String... sides) {
        return Stream.of(sides)
                .map(side -> "{\"side\":\"" + side + "\",\"body\":\"이유\"}")
                .collect(Collectors.joining(",", "{\"reasonOptions\":[", "]}"));
    }

    private List<String> statuses() {
        return jdbc.queryForList("select status from ai_call where member_id = ?", String.class, ID);
    }
}
