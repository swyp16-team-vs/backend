package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiCallException;
import com.swyp.vs.ai.AiPrompt;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.common.notification.AlertNotifier;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.response.CreatePollResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.reward.UnlockedBadge;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class PollCreateServiceTest {

    private static final long ID = AiMemberFixture.ID;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String MEANINGLESS_SCHEMA = "meaningless_check";

    @Autowired
    private PollCreateService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ApplicationEvents applicationEvents;

    @MockitoBean
    private AiTextClient client;

    @MockitoBean
    private AlertNotifier notifier;

    @BeforeEach
    void setUp() {
        // 검토 건수를 전체 테이블로 검증하므로 다른 테스트가 남긴 검토가 섞이지 않게 한다.
        DatabaseCleaner.clean(jdbc);
        AiMemberFixture.create(jdbc);
        answerMeaningless("{\"meaningless\":false}");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from review");
        // 포인트가 근거 이벤트를 참조하므로 먼저 지운다.
        jdbc.update("delete from point where member_id = ?", ID);
        jdbc.update("delete from server_event where member_id = ?", ID);
        jdbc.update("delete from poll where author_id = ?", ID);
        jdbc.update("delete from withdrawal_guard where member_id = ?", ID);
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 사연과_이유와_PENDING_판결과_이벤트를_함께_저장하고_판결_생성을_요청한다() {
        CreatePollResponse response = create(key(), request()).response();

        assertThat(response.slug()).isNotBlank();
        assertThat(response.aiVerdictStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(response.privacyWarning()).isFalse();
        // 보상 연결 뒤로 첫 등록은 첫 사연 +50과 일반 등록 +20을 받는다. 레벨 2는 100점부터라 오르지 않는다.
        assertThat(response.reward().earnedPoints()).isEqualTo(70);
        assertThat(response.reward().levelUp()).isFalse();
        // 뱃지 연결 뒤로 첫 등록은 첫 사연 뱃지를 해금한다.
        assertThat(response.reward().unlockedBadges()).containsExactly(new UnlockedBadge(2, "첫 사연"));
        assertThat(count("poll")).isEqualTo(1);
        assertThat(count("ai_verdict")).isEqualTo(1);
        assertThat(count("server_event")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select author_device_id from poll where author_id = ?", Long.class, ID))
                .isEqualTo(ID);
        assertThat(applicationEvents.stream(AiVerdictRequested.class).count()).isEqualTo(1);
        // AI 검사가 통과하면 검토 대상이 아니다.
        assertThat(jdbc.queryForObject("select count(*) from review", Integer.class))
                .isZero();
    }

    @Test
    void 기기를_모르면_작성자_기기_없이_등록한다() {
        service.create(ID, null, key(), request());

        assertThat(jdbc.queryForObject("select author_device_id from poll where author_id = ?", Long.class, ID))
                .isNull();
        assertThat(jdbc.queryForObject("select device_id from server_event where member_id = ?", Long.class, ID))
                .isNull();
    }

    @Test
    void AI_검사를_기다리는_동안_탈퇴가_접수되면_등록하지_않는다() {
        willAnswer(invocation -> {
                    jdbc.update(
                            "insert into withdrawal_guard (member_id, subject_digest, requested_at, expires_at)"
                                    + " values (?, ?, now(6), now(6))",
                            ID,
                            new byte[32]);
                    return "{\"meaningless\":false}";
                })
                .given(client)
                .generateJson(any());

        assertThatThrownBy(() -> create(key(), request()))
                .satisfies(error -> assertThat(
                                ((BusinessException) error).getErrorCode().name())
                        .isEqualTo("AUTH_REQUIRED"));
        assertThat(count("poll")).isZero();
    }

    @Test
    void 양자택일_이유는_쪽마다_받은_순서로_저장하고_기타를_맨_뒤에_붙인다() {
        create(key(), request());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select side, body, is_edited, display_order from reason_option order by side, display_order");
        assertThat(rows)
                .extracting(row -> row.get("side") + ":" + row.get("display_order") + ":" + row.get("body"))
                .containsExactly("A:1:짜장면이 더 든든해요", "A:2:기타: 자유로운 의견", "B:1:얼큰한 게 당기는 날이에요", "B:2:기타: 자유로운 의견");
        assertThat(rows.get(2).get("is_edited")).isIn(true, 1);
        assertThat(rows.get(0).get("is_edited")).isIn(false, 0);
    }

    @Test
    void 요청에_기타_문구가_있으면_빼고_서버가_쪽마다_한_번만_붙인다() {
        create(
                key(),
                requestWith(List.of(
                        new ReasonOptionInput(Side.A, "짜장면이 더 든든해요", false),
                        new ReasonOptionInput(Side.A, "기타: 자유로운 의견", false),
                        new ReasonOptionInput(Side.B, " 기타: 자유로운 의견 ", false))));

        assertThat(jdbc.queryForList(
                        "select concat(side, ':', body) from reason_option order by side, display_order", String.class))
                .containsExactly("A:짜장면이 더 든든해요", "A:기타: 자유로운 의견", "B:기타: 자유로운 의견");
    }

    @Test
    void 정도형은_공통_이유_뒤에_기타_한_줄만_붙인다() {
        var request = new CreatePollRequest(
                "친구가 답장을 안 해요",
                Category.FRIEND,
                JudgeType.SCALE,
                PollDuration.HOURS_24,
                "읽고 답 안 한 친구",
                "답을 기다린 친구",
                "",
                List.of(
                        new ReasonOptionInput(Side.COMMON, "바빴을 수 있어요", false),
                        new ReasonOptionInput(Side.COMMON, "먼저 연락하는 게 좋아요", null)));

        create(key(), request);

        assertThat(jdbc.queryForList("select display_order from reason_option where side = 'COMMON' order by 1"))
                .extracting(row -> row.get("display_order"))
                .containsExactly(1, 2, 3);
    }

    @Test
    void 정도형은_A와_B_이유를_쪽과_함께_저장하고_기타는_쪽_없이_하나만_붙인다() {
        create(
                key(),
                scaleWith(List.of(
                        new ReasonOptionInput(Side.B, "기다리는 사람도 있어요", false),
                        new ReasonOptionInput(Side.A, "바빴을 수 있어요", false),
                        new ReasonOptionInput(Side.A, "답할 의무는 없어요", false))));

        assertThat(jdbc.queryForList(
                        "select concat(side, display_order, body) from reason_option order by side, display_order",
                        String.class))
                .containsExactly("A1바빴을 수 있어요", "A2답할 의무는 없어요", "B1기다리는 사람도 있어요", "COMMON1기타: 자유로운 의견");
    }

    @Test
    void 정도형도_한쪽_이유가_3개를_넘으면_거절한다() {
        var fourOnA = scaleWith(IntStream.rangeClosed(1, 4)
                .mapToObj(i -> new ReasonOptionInput(Side.A, "이유 " + i, false))
                .toList());

        assertThatThrownBy(() -> create(key(), fourOnA))
                .satisfies(error -> assertCode(error, CommonErrorCode.COMMON_VALIDATION_FAILED));
    }

    private static CreatePollRequest scaleWith(List<ReasonOptionInput> reasons) {
        return new CreatePollRequest(
                "친구가 답장을 안 해요",
                Category.FRIEND,
                JudgeType.SCALE,
                PollDuration.HOURS_24,
                "읽씹해도 된다",
                "답은 했어야 한다",
                "",
                reasons);
    }

    @Test
    void 이유가_없어도_등록하고_기타만_붙는다() {
        create(key(), requestWith(List.of()));

        assertThat(count("reason_option")).isEqualTo(2);
    }

    @Test
    void 판결_방식과_맞지_않거나_쪽별_개수를_넘는_이유는_거절한다() {
        var commonOnBinary = requestWith(List.of(new ReasonOptionInput(Side.COMMON, "이유", false)));
        var fourOnA = requestWith(List.of(
                new ReasonOptionInput(Side.A, "1", false),
                new ReasonOptionInput(Side.A, "2", false),
                new ReasonOptionInput(Side.A, "3", false),
                new ReasonOptionInput(Side.A, "4", false)));

        assertThatThrownBy(() -> create(key(), commonOnBinary))
                .satisfies(error -> assertCode(error, CommonErrorCode.COMMON_VALIDATION_FAILED));
        assertThatThrownBy(() -> create(key(), fourOnA))
                .satisfies(error -> assertCode(error, CommonErrorCode.COMMON_VALIDATION_FAILED));
        assertThat(count("poll")).isZero();
    }

    @Test
    void 멱등_키가_UUID가_아니면_거절한다() {
        assertThatThrownBy(() -> service.create(ID, ID, "not-a-uuid", request()))
                .satisfies(error -> assertCode(error, CommonErrorCode.COMMON_VALIDATION_FAILED));
    }

    @Test
    void 욕설이면_거절하고_AI도_호출하지_않고_아무것도_저장하지_않는다() {
        var request = new CreatePollRequest(
                "씨발 점심", Category.DAILY, JudgeType.BINARY, PollDuration.HOURS_24, "짜장면", "짬뽕", "", List.of());

        assertThatThrownBy(() -> create(key(), request)).satisfies(error -> {
            assertCode(error, ModerationErrorCode.MODERATION_PROFANITY_DETECTED);
            assertThat(((BusinessException) error).getErrors())
                    .extracting(e -> e.field())
                    .containsExactly("title");
        });
        assertThat(count("poll")).isZero();
        assertThat(count("ai_call")).isZero();
    }

    @Test
    void 이유_선택지의_욕설도_필드_위치와_함께_거절한다() {
        var request = requestWith(List.of(
                new ReasonOptionInput(Side.A, "괜찮은 이유", false), new ReasonOptionInput(Side.B, "병신 같은 이유", true)));

        assertThatThrownBy(() -> create(key(), request))
                .satisfies(error -> assertThat(((BusinessException) error).getErrors())
                        .extracting(e -> e.field())
                        .containsExactly("reasonOptions[1].body"));
    }

    @Test
    void 의미_없는_내용이면_거절하고_저장하지_않는다() {
        answerMeaningless("{\"meaningless\":true}");

        assertThatThrownBy(() -> create(key(), request()))
                .satisfies(error -> assertCode(error, ModerationErrorCode.MODERATION_MEANINGLESS_CONTENT));
        assertThat(count("poll")).isZero();
        assertThat(jdbc.queryForObject(
                        "select status from ai_call where member_id = ? and type = 'TEXT_CHECK'", String.class, ID))
                .isEqualTo("READY");
    }

    @Test
    void AI_검사가_실패하면_등록하고_검토_대상으로_기록해_slug와_사유만_알린다() {
        willThrow(new AiCallException("timeout", true))
                .given(client)
                .generateJson(argThat(prompt -> prompt != null && MEANINGLESS_SCHEMA.equals(prompt.schemaName())));

        CreatePollResponse response = create(key(), request()).response();

        assertThat(count("poll")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from review where target_type = 'POLL'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "select status from ai_call where member_id = ? and type = 'TEXT_CHECK'", String.class, ID))
                .isEqualTo("FAILED");
        verify(notifier, timeout(3000)).send(contains(response.slug()));
        verify(notifier, timeout(3000))
                .send(argThat(message -> !message.contains("오늘 점심") && !message.contains("짜장면")));
    }

    @Test
    void AI_검사_하루_상한을_넘으면_AI를_부르지_않고_등록해_검토_대상으로_기록한다() {
        for (int i = 0; i < 10; i++) {
            jdbc.update(
                    "insert into ai_call (member_id, type, status, requested_at) values (?, 'TEXT_CHECK', 'READY', ?)",
                    ID,
                    LocalDateTime.ofInstant(LocalDate.now(KST).atStartOfDay(KST).toInstant(), ZoneOffset.UTC));
        }

        CreatePollResponse response = create(key(), request()).response();

        assertThat(count("poll")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from review", Integer.class))
                .isEqualTo(1);
        verify(client, never())
                .generateJson(argThat(prompt -> prompt != null && MEANINGLESS_SCHEMA.equals(prompt.schemaName())));
        verify(notifier, timeout(3000)).send(contains(response.slug()));
    }

    @Test
    void 개인정보_형식은_경고만_하고_등록한다() {
        var request = new CreatePollRequest(
                "연락처 공유할까요",
                Category.DAILY,
                JudgeType.BINARY,
                PollDuration.HOURS_24,
                "공유",
                "비공개",
                "제 번호는 010-1234-5678이에요",
                List.of());

        CreatePollResponse response = create(key(), request).response();

        assertThat(response.privacyWarning()).isTrue();
        assertThat(count("poll")).isEqualTo(1);
    }

    @Test
    void 같은_키와_같은_본문을_다시_보내면_기존_사연을_돌려주고_AI도_다시_부르지_않는다() {
        String key = key();
        var first = create(key, request());

        var second = create(key, request());

        assertThat(second.replayed()).isTrue();
        assertThat(second.response().slug()).isEqualTo(first.response().slug());
        assertThat(second.response().reward()).isNull();
        assertThat(count("poll")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from ai_call where type = 'TEXT_CHECK'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void 재전송의_개인정보_경고도_같은_본문이면_같다() {
        String key = key();
        var request = new CreatePollRequest(
                "연락처 공유할까요",
                Category.DAILY,
                JudgeType.BINARY,
                PollDuration.HOURS_24,
                "공유",
                "비공개",
                "010-1234-5678",
                List.of());
        create(key, request);

        assertThat(create(key, request).response().privacyWarning()).isTrue();
    }

    @Test
    void 같은_키에_다른_본문이_오면_422로_거절한다() {
        String key = key();
        create(key, request());

        var different = new CreatePollRequest(
                "다른 제목이에요", Category.DAILY, JudgeType.BINARY, PollDuration.HOURS_24, "짜장면", "짬뽕", "", List.of());

        assertThatThrownBy(() -> create(key, different))
                .satisfies(error -> assertCode(error, CommonErrorCode.COMMON_IDEMPOTENCY_KEY_REUSED));
        assertThat(count("poll")).isEqualTo(1);
    }

    @Test
    void 하루_다섯_건까지만_등록하고_상한이면_AI_검사도_하지_않는다() {
        for (int i = 0; i < 5; i++) {
            create(key(), request());
        }

        assertThatThrownBy(() -> create(key(), request()))
                .satisfies(error -> assertCode(error, PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED));
        assertThat(count("poll")).isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from ai_call where type = 'TEXT_CHECK'", Integer.class))
                .isEqualTo(5);
    }

    @Test
    void 어제_KST에_등록한_사연은_하루_상한에_세지_않는다() {
        for (int i = 0; i < 5; i++) {
            create(key(), request());
        }
        jdbc.update(
                "update poll set created_at = ?, expires_at = ? where author_id = ?",
                LocalDateTime.ofInstant(
                        LocalDate.now(KST).atStartOfDay(KST).toInstant().minusSeconds(1), ZoneOffset.UTC),
                LocalDateTime.ofInstant(
                        LocalDate.now(KST).atStartOfDay(KST).toInstant().plusSeconds(3600), ZoneOffset.UTC),
                ID);

        assertThat(create(key(), request()).response().slug()).isNotBlank();
    }

    /**
     * 동시성 : 하루 5건 상한을 회원 행 잠금으로 지킨다. 잠금이 없으면 모두 4건을 센 채 통과해 5건을 넘는다.
     */
    @Test
    void 같은_회원이_동시에_등록해도_하루_다섯_건을_넘지_않는다() throws Exception {
        int threads = 8;
        List<Object> outcomes = runConcurrently(threads, index -> create(key(), request()));

        long succeeded = outcomes.stream()
                .filter(outcome -> !(outcome instanceof Throwable))
                .count();
        assertThat(succeeded).isEqualTo(5);
        assertThat(outcomes.stream().filter(outcome -> outcome instanceof Throwable))
                .allSatisfy(error -> assertCode((Throwable) error, PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED));
        assertThat(count("poll")).isEqualTo(5);
        assertThat(count("server_event")).isEqualTo(5);
        assertThat(count("ai_verdict")).isEqualTo(5);
    }

    /** 동시성 : 같은 키로 동시에 보내도 사연은 한 건이고 모두 같은 slug를 받는다. */
    @Test
    void 같은_키로_동시에_보내도_사연은_한_건이다() throws Exception {
        String key = key();
        List<Object> outcomes = runConcurrently(6, index -> create(key, request()));

        assertThat(outcomes).noneMatch(outcome -> outcome instanceof Throwable);
        assertThat(outcomes.stream()
                        .map(outcome ->
                                ((PollCreateService.Result) outcome).response().slug())
                        .distinct())
                .hasSize(1);
        assertThat(count("poll")).isEqualTo(1);
        assertThat(count("server_event")).isEqualTo(1);
        assertThat(applicationEvents.stream(AiVerdictRequested.class).count()).isEqualTo(1);
    }

    private PollCreateService.Result create(String key, CreatePollRequest request) {
        return service.create(ID, ID, key, request);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static CreatePollRequest request() {
        return requestWith(List.of(
                new ReasonOptionInput(Side.A, "짜장면이 더 든든해요", false),
                new ReasonOptionInput(Side.B, "얼큰한 게 당기는 날이에요", true)));
    }

    private static CreatePollRequest requestWith(List<ReasonOptionInput> reasons) {
        return new CreatePollRequest(
                "오늘 점심 뭐 먹을까요?", Category.DAILY, JudgeType.BINARY, PollDuration.HOURS_24, "짜장면", "짬뽕", "", reasons);
    }

    /** 의미 없는 내용 검사에는 json을 돌려주고, 판결 생성처럼 다른 호출은 실패시켜 비동기 처리가 테스트에 끼어들지 않게 한다. */
    private void answerMeaningless(String json) {
        // given(...)으로 다시 스터빙하면 앞선 스텁이 null 인자로 한 번 실행되므로 willAnswer().given() 형태를 쓴다.
        willAnswer(invocation -> {
                    AiPrompt prompt = invocation.getArgument(0);
                    if (MEANINGLESS_SCHEMA.equals(prompt.schemaName())) {
                        return json;
                    }
                    throw new AiCallException("not for this test", false);
                })
                .given(client)
                .generateJson(any());
    }

    private int count(String table) {
        return switch (table) {
            case "poll" -> jdbc.queryForObject("select count(*) from poll where author_id = ?", Integer.class, ID);
            case "ai_verdict" ->
                jdbc.queryForObject(
                        "select count(*) from ai_verdict v join poll p on p.id = v.poll_id where p.author_id = ?",
                        Integer.class,
                        ID);
            case "reason_option" ->
                jdbc.queryForObject(
                        "select count(*) from reason_option r join poll p on p.id = r.poll_id where p.author_id = ?",
                        Integer.class,
                        ID);
            case "server_event" ->
                jdbc.queryForObject("select count(*) from server_event where member_id = ?", Integer.class, ID);
            case "ai_call" ->
                jdbc.queryForObject("select count(*) from ai_call where member_id = ?", Integer.class, ID);
            default -> throw new IllegalArgumentException(table);
        };
    }

    private static void assertCode(Throwable error, ErrorCode expected) {
        assertThat(error).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) error).getErrorCode()).isEqualTo(expected);
    }

    /** 모든 스레드를 한꺼번에 시작하고 결과 또는 예외를 모은다. */
    private List<Object> runConcurrently(int threads, java.util.function.IntFunction<Object> task) throws Exception {
        var start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.apply(index);
                }));
            }
            start.countDown();
        }
        List<Object> outcomes = new ArrayList<>();
        for (Future<Object> future : futures) {
            try {
                outcomes.add(future.get());
            } catch (ExecutionException exception) {
                outcomes.add(exception.getCause());
            }
        }
        return outcomes;
    }
}
