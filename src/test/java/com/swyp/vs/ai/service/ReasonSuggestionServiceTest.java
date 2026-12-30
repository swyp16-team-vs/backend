package com.swyp.vs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.domain.Category;
import com.swyp.vs.ai.domain.JudgeType;
import com.swyp.vs.ai.domain.ReasonScope;
import com.swyp.vs.ai.domain.Side;
import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest;
import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest.ExistingReason;
import com.swyp.vs.ai.dto.response.ReasonSuggestionResponse.Reason;
import com.swyp.vs.ai.exception.AiErrorCode;
import com.swyp.vs.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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

    @Test
    void 정도형도_A와_B를_3개씩_만들고_한쪽으로_몰리면_실패한다() {
        when(client.generateJson(any()))
                .thenReturn(json("A", "A", "A", "B", "B", "B"))
                .thenReturn(json("COMMON", "COMMON", "COMMON", "COMMON", "COMMON", "COMMON"));

        assertThat(service.suggest(ID, scale("친구가 답장을 안 해요")).reasonOptions())
                .extracting(Reason::side)
                .containsExactly(Side.A, Side.A, Side.A, Side.B, Side.B, Side.B);
        assertThatThrownBy(() -> service.suggest(ID, scale("다른 제목"))).isInstanceOf(BusinessException.class);
    }

    @Test
    void 요청한_40자를_넘어도_100자까지는_받는다() {
        when(client.generateJson(any()))
                .thenReturn(json("A", "A", "A", "B", "B", "B").replace("이유", "가".repeat(100)))
                .thenReturn(json("A", "A", "A", "B", "B", "B").replace("이유", "가".repeat(101)));

        assertThat(service.suggest(ID, all("점심 메뉴")).reasonOptions()).hasSize(6);
        assertThatThrownBy(() -> service.suggest(ID, all("저녁 메뉴"))).isInstanceOf(BusinessException.class);
    }

    @Test
    void 이전_프롬프트로_만든_결과는_재사용하지_않는다() throws Exception {
        when(client.generateJson(any())).thenReturn(json("A", "A", "A", "B", "B", "B"));
        // 프롬프트 버전이 없던 때의 해시로 저장된 정도형 결과를 재현한다.
        byte[] oldHash =
                MessageDigest.getInstance("SHA-256").digest("점심 메뉴\nSCALE\n짜장면\n짬뽕\n".getBytes(StandardCharsets.UTF_8));
        jdbc.update(
                "insert into ai_call (member_id, type, status, input_hash, result, requested_at)"
                        + " values (?, 'REASON', 'READY', ?, ?, utc_timestamp(6))",
                ID,
                oldHash,
                json("COMMON", "COMMON", "COMMON", "COMMON", "COMMON", "COMMON"));

        assertThat(service.suggest(ID, scale("점심 메뉴")).reasonOptions())
                .extracting(Reason::side)
                .doesNotContain(Side.COMMON);
        verify(client, times(1)).generateJson(any());
    }

    @Test
    void 제목이_없으면_카테고리와_함께_보내_제목과_이유를_한_번에_받는다() {
        when(client.generateJson(any())).thenReturn(withTitle(" 점심 뭐 먹을까? "));

        var first = service.suggest(ID, first(Category.DAILY));
        var again = service.suggest(ID, first(Category.DAILY));

        assertThat(first.title()).isEqualTo("점심 뭐 먹을까?");
        assertThat(first.reasonOptions()).hasSize(6);
        assertThat(first.remainingToday()).isEqualTo(14);
        assertThat(again).isEqualTo(first);
        var prompt = ArgumentCaptor.forClass(AiPrompt.class);
        verify(client, times(1)).generateJson(prompt.capture());
        assertThat(prompt.getValue().input()).contains("\"category\":\"DAILY\"").doesNotContain("\"title\"");
        assertThat(prompt.getValue().schema().toString()).contains("title");
    }

    @Test
    void 제목이_있으면_이유만_요청하고_AI가_제목을_보내도_무시한다() {
        when(client.generateJson(any())).thenReturn(withTitle("AI가 바꾼 제목?"));

        assertThat(service.suggest(ID, all("내가 쓴 제목")).title()).isNull();

        var prompt = ArgumentCaptor.forClass(AiPrompt.class);
        verify(client).generateJson(prompt.capture());
        assertThat(prompt.getValue().input()).contains("내가 쓴 제목");
        assertThat(prompt.getValue().schema().toString()).doesNotContain("title");
    }

    @ParameterizedTest
    @ValueSource(strings = {"점심 뭐 먹을까\u061F", "점심 뭐 먹을까\uFF1F"})
    void 다른_문자의_물음표는_일반_물음표로_바꾼다(String title) {
        when(client.generateJson(any())).thenReturn(withTitle(title));

        assertThat(service.suggest(ID, first(null)).title()).isEqualTo("점심 뭐 먹을까?");
    }

    @Test
    void 카테고리가_바뀌면_다시_생성한다() {
        when(client.generateJson(any())).thenReturn(withTitle("점심 뭐 먹을까?"));

        service.suggest(ID, first(Category.DAILY));
        service.suggest(ID, first(Category.HUMOR));

        verify(client, times(2)).generateJson(any());
    }

    @Test
    void 만든_제목이_없거나_등록할_수_없는_길이면_실패한다() {
        when(client.generateJson(any()))
                .thenReturn(json("A", "A", "A", "B", "B", "B"))
                .thenReturn(withTitle(" ? "))
                .thenReturn(withTitle("가".repeat(101)));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.suggest(ID, first(null))).isInstanceOf(BusinessException.class);
        }
        assertThat(statuses()).containsExactly("FAILED", "FAILED", "FAILED");
    }

    private static ReasonSuggestionRequest first(Category category) {
        return new ReasonSuggestionRequest(null, category, JudgeType.BINARY, "짜장면", "짬뽕", null, null, null, null);
    }

    private static String withTitle(String title) {
        return json("A", "A", "A", "B", "B", "B").replaceFirst("\\{", "{\"title\":\"" + title + "\",");
    }

    private static ReasonSuggestionRequest scale(String title) {
        return new ReasonSuggestionRequest(title, null, JudgeType.SCALE, "짜장면", "짬뽕", null, null, null, null);
    }

    private static ReasonSuggestionRequest all(String title) {
        return new ReasonSuggestionRequest(title, null, JudgeType.BINARY, "짜장면", "짬뽕", null, null, null, null);
    }

    private static ReasonSuggestionRequest item(String existing) {
        return new ReasonSuggestionRequest(
                "점심 메뉴",
                null,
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
