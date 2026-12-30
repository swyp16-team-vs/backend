package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.ReviewReason;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import com.swyp.vs.moderation.service.ModerationService;
import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 잠금과 커밋 뒤 이벤트를 확인하려고 테스트 트랜잭션 없이 실제로 커밋한다. 검사기는 컨트롤러도 구현체를 주입받아 구현체째 바꾼다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PollEditServiceTest {

    private static final long AUTHOR = AiMemberFixture.ID;
    private static final String BINARY_A = "{\"decision\":\"A\",\"summary\":[\"첫 줄\",\"둘째 줄\"]}";
    private static final List<ReasonOptionInput> REASONS =
            List.of(new ReasonOptionInput(Side.A, "든든해요", false), new ReasonOptionInput(Side.B, "얼큰해요", true));

    @Autowired
    private PollEditService service;

    @Autowired
    private PollEditor editor;

    @Autowired
    private PollDeleteService deleteService;

    @Autowired
    private PollRepository polls;

    @Autowired
    private ReasonOptionRepository reasons;

    @Autowired
    private AiVerdictRepository verdicts;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ThreadPoolTaskExecutor applicationTaskExecutor;

    @MockitoBean
    private AiTextClient client;

    @MockitoBean
    private ModerationService moderation;

    @MockitoBean
    private PollVoteReader votes;

    private Long pollId;
    private String slug;

    @BeforeEach
    void setUp() {
        AiMemberFixture.create(jdbc);
        transactions.executeWithoutResult(status -> {
            Poll poll = polls.save(Poll.create(
                    AUTHOR,
                    null,
                    "점심 메뉴",
                    Category.DAILY,
                    JudgeType.BINARY,
                    "짜장면",
                    "짬뽕",
                    "",
                    PollDuration.HOURS_24,
                    Instant.now().minus(Duration.ofHours(1))));
            reasons.save(ReasonOption.create(poll, Side.A, "원래 이유", false, 1));
            verdicts.save(AiVerdict.pending(poll, poll.getCreatedAt()));
            pollId = poll.getId();
            slug = poll.getSlug();
        });
        when(moderation.checkForEdit(anyLong(), any(), any(), anyList()))
                .thenReturn(new RegistrationCheck(false, null));
        when(client.model()).thenReturn("test-model");
        when(client.generateJson(any())).thenReturn(BINARY_A);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        // 이 테스트가 시작한 비동기 판결 생성이 다음 테스트의 AI 호출 검증에 섞이지 않게 끝날 때까지 기다린다.
        awaitAsyncIdle();
        // 이유 선택지와 판결은 사연 삭제를 따라 지워진다.
        jdbc.update("delete from poll where id = ?", pollId);
        AiMemberFixture.delete(jdbc);
    }

    @Test
    void 응답의_기타를_그대로_돌려보내도_기타는_쪽마다_한_번만_남는다() {
        var echoed = List.of(
                new ReasonOptionInput(Side.A, "든든해요", false),
                new ReasonOptionInput(Side.A, ReasonOptions.OTHER_REASON, false),
                new ReasonOptionInput(Side.B, "얼큰해요", true),
                new ReasonOptionInput(Side.B, ReasonOptions.OTHER_REASON, false));

        service.edit(AUTHOR, slug, request("저녁 메뉴", null, echoed));

        assertThat(reasonBodies())
                .containsExactly("든든해요", ReasonOptions.OTHER_REASON, "얼큰해요", ReasonOptions.OTHER_REASON);
    }

    @Test
    void 내용을_바꾸면_이유_선택지를_교체하고_AI_판결을_다시_만든다() {
        EditPollResponse response = service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        assertThat(response.title()).isEqualTo("저녁 메뉴");
        assertThat(response.aiVerdictStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(response.reasonOptions())
                .extracting(
                        EditPollResponse.Reason::side, EditPollResponse.Reason::body, EditPollResponse.Reason::edited)
                .containsExactly(
                        tuple(Side.A, "든든해요", false),
                        tuple(Side.A, ReasonOptions.OTHER_REASON, false),
                        tuple(Side.B, "얼큰해요", true),
                        tuple(Side.B, ReasonOptions.OTHER_REASON, false));
        assertThat(pollRow()).containsEntry("revision", 2);
        assertThat(verdictRow()).containsEntry("poll_revision", 2).containsEntry("attempt_count", 2);
        // 커밋 뒤 비동기로 생성이 시작된다.
        verify(client, timeout(5000)).generateJson(any());
    }

    @Test
    void 바뀐_문구만_검사에_넘기고_AI_검사에는_수정_후_사연_전체를_넘긴다() {
        service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        var changed = ArgumentCaptor.forClass(StoryText.class);
        var edited = ArgumentCaptor.forClass(StoryText.class);
        verify(moderation).checkForEdit(eq(AUTHOR), changed.capture(), edited.capture(), eq(List.of("든든해요", "얼큰해요")));
        assertThat(changed.getValue()).isEqualTo(new StoryText("저녁 메뉴", null, null, null));
        assertThat(edited.getValue()).isEqualTo(new StoryText("저녁 메뉴", "짜장면", "짬뽕", ""));
    }

    @Test
    void 카테고리와_기한만_바꾸면_판결과_이유_선택지는_그대로다() {
        makeReady();

        EditPollResponse response = service.edit(
                AUTHOR,
                slug,
                new EditPollRequest(null, Category.LOVE, null, PollDuration.DAYS_3, null, null, null, null));

        assertThat(response.category()).isEqualTo(Category.LOVE);
        assertThat(response.aiVerdictStatus()).isEqualTo(AiVerdictStatus.READY);
        assertThat(response.reasonOptions())
                .extracting(EditPollResponse.Reason::body)
                .containsExactly("원래 이유");
        assertThat(pollRow()).containsEntry("revision", 1);
        assertThat(verdictRow()).containsEntry("attempt_count", 1).containsEntry("status", "READY");
        verify(client, never()).generateJson(any());
    }

    @Test
    void 공백만_다른_같은_값으로_다시_보내면_revision과_AI_호출이_반복되지_않는다() {
        makeReady();

        service.edit(AUTHOR, slug, request(" 점심  메뉴 ", null, REASONS));

        assertThat(pollRow()).containsEntry("revision", 1).containsEntry("title", "점심 메뉴");
        assertThat(verdictRow()).containsEntry("attempt_count", 1).containsEntry("status", "READY");
        verify(client, never()).generateJson(any());
    }

    @Test
    void 전체_시도를_다_썼으면_수정은_저장하고_판결은_재시도_제외로_둔다() {
        makeReady();
        jdbc.update("update ai_verdict set attempt_count = 5 where poll_id = ?", pollId);

        EditPollResponse response = service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        assertThat(response.aiVerdictStatus()).isEqualTo(AiVerdictStatus.FAILED);
        assertThat(pollRow()).containsEntry("title", "저녁 메뉴");
        assertThat(verdictRow())
                .containsEntry("status", "FAILED")
                .containsEntry("retry_excluded", true)
                .containsEntry("decision_value", null);
        verify(client, never()).generateJson(any());
    }

    @Test
    void AI_검사를_못_하면_수정하고_검토_대상으로_표시한다() {
        when(moderation.checkForEdit(anyLong(), any(), any(), anyList()))
                .thenReturn(new RegistrationCheck(true, ReviewReason.AI_LIMIT_EXCEEDED));

        EditPollResponse response = service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        assertThat(response.privacyWarning()).isTrue();
        verify(moderation).queueForReview(pollId, slug, ReviewReason.AI_LIMIT_EXCEEDED);
    }

    @Test
    void 검사에서_거절되면_아무것도_바뀌지_않는다() {
        when(moderation.checkForEdit(anyLong(), any(), any(), anyList()))
                .thenThrow(new BusinessException(ModerationErrorCode.MODERATION_PROFANITY_DETECTED));

        assertError(
                () -> service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS)),
                ModerationErrorCode.MODERATION_PROFANITY_DETECTED);

        assertThat(pollRow()).containsEntry("title", "점심 메뉴").containsEntry("revision", 1);
        assertThat(reasonBodies()).containsExactly("원래 이유");
        assertThat(verdictRow()).containsEntry("attempt_count", 1);
    }

    @Test
    void 내용을_바꾸는데_이유_선택지가_없으면_검사_전에_거절한다() {
        assertError(
                () -> service.edit(AUTHOR, slug, request("저녁 메뉴", null, null)),
                CommonErrorCode.COMMON_VALIDATION_FAILED);
        verify(moderation, never()).checkForEdit(anyLong(), any(), any(), anyList());
    }

    @Test
    void 판결_방식에_맞지_않는_이유_선택지는_거절한다() {
        assertError(
                () -> service.edit(
                        AUTHOR, slug, request(null, null, List.of(new ReasonOptionInput(Side.COMMON, "애매해요", false)))),
                CommonErrorCode.COMMON_VALIDATION_FAILED);
    }

    @Test
    void 정도형으로_바꾸면_공통_이유와_기타_하나로_교체한다() {
        EditPollResponse response = service.edit(
                AUTHOR,
                slug,
                request(null, JudgeType.SCALE, List.of(new ReasonOptionInput(Side.COMMON, "애매해요", false))));

        assertThat(response.judgeType()).isEqualTo(JudgeType.SCALE);
        assertThat(response.reasonOptions())
                .extracting(EditPollResponse.Reason::side)
                .containsExactly(Side.COMMON, Side.COMMON);
    }

    @Test
    void 정도형으로_바꾸면서_A와_B_이유를_보내면_쪽을_유지하고_기타는_쪽_없이_하나만_붙인다() {
        EditPollResponse response = service.edit(AUTHOR, slug, request(null, JudgeType.SCALE, REASONS));

        assertThat(response.reasonOptions())
                .extracting(EditPollResponse.Reason::side, EditPollResponse.Reason::body)
                .containsExactly(
                        tuple(Side.A, "든든해요"), tuple(Side.B, "얼큰해요"), tuple(Side.COMMON, ReasonOptions.OTHER_REASON));
    }

    @Test
    void 이미_지난_기한이면_검사_전에_거절한다() {
        // 4시간 전에 만든 사연이라 3시간 기한은 이미 지났다.
        jdbc.update(
                "update poll set created_at = ?, expires_at = ? where id = ?",
                past().minusHours(4),
                past().plusHours(20),
                pollId);

        assertError(
                () -> service.edit(
                        AUTHOR,
                        slug,
                        new EditPollRequest(null, null, null, PollDuration.HOURS_3, null, null, null, null)),
                PollErrorCode.POLL_DURATION_ALREADY_PASSED);
        verify(moderation, never()).checkForEdit(anyLong(), any(), any(), anyList());
    }

    @Test
    void 거절_조건() {
        assertError(() -> service.edit(1L, slug, request("저녁", null, REASONS)), PollErrorCode.POLL_NOT_AUTHOR);
        assertError(() -> service.edit(AUTHOR, "없는-slug", request("저녁", null, REASONS)), PollErrorCode.POLL_NOT_FOUND);

        when(votes.tally(List.of(pollId))).thenReturn(Map.of(pollId, new VoteTally(1, 10)));
        assertError(() -> service.edit(AUTHOR, slug, request("저녁", null, REASONS)), PollErrorCode.POLL_HAS_VOTES);
        when(votes.tally(List.of(pollId))).thenReturn(Map.of());

        jdbc.update("update poll set visibility = 'PENDING' where id = ?", pollId);
        assertError(() -> service.edit(AUTHOR, slug, request("저녁", null, REASONS)), PollErrorCode.POLL_NOT_EDITABLE);

        jdbc.update("update poll set visibility = 'PUBLIC', expires_at = ? where id = ?", past(), pollId);
        assertError(() -> service.edit(AUTHOR, slug, request("저녁", null, REASONS)), PollErrorCode.POLL_ALREADY_CLOSED);

        jdbc.update("update poll set visibility = 'DELETED', deleted_at = ? where id = ?", past(), pollId);
        assertError(() -> service.edit(AUTHOR, slug, request("저녁", null, REASONS)), PollErrorCode.POLL_DELETED);

        verify(moderation, never()).checkForEdit(anyLong(), any(), any(), anyList());
    }

    /** 동시성 : 사연 행 잠금이 없으면 읽고 고치는 사이에 다른 수정이 끼어들어 revision 증가가 사라진다. */
    @Test
    void 같은_사연을_동시에_수정해도_수정이_하나도_사라지지_않는다() throws Exception {
        int threads = 10;
        var start = new CountDownLatch(1);
        List<Future<EditPollResponse>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                String title = "저녁 메뉴 " + i;
                futures.add(executor.submit(() -> {
                    start.await();
                    return service.edit(AUTHOR, slug, request(title, null, REASONS));
                }));
            }
            start.countDown();
        }
        for (Future<EditPollResponse> future : futures) {
            future.get();
        }

        assertThat(pollRow()).containsEntry("revision", 1 + threads);
        // 처음 1회에 수정마다 1회씩 더하다 5회에서 멈추고, 그 뒤 수정은 판결 없이 진행한다.
        assertThat(verdictRow())
                .containsEntry("poll_revision", 1 + threads)
                .containsEntry("attempt_count", AiVerdict.ATTEMPT_LIMIT)
                .containsEntry("status", "FAILED")
                .containsEntry("retry_excluded", true);
        assertThat(reasonBodies())
                .containsExactly("든든해요", ReasonOptions.OTHER_REASON, "얼큰해요", ReasonOptions.OTHER_REASON);
    }

    /**
     * 동시성 : 수정이 사연 행을 잠그고 저장하는 동안 삭제가 들어오면 삭제는 수정이 커밋될 때까지 기다린 뒤 최신 행을 지운다.
     * 삭제가 잠그지 않으면 수정 전에 읽은 행 전체로 덮어써 수정 내용이 사라지고 사연과 판결의 revision이 어긋난다.
     */
    @Test
    void 저장_중에_들어온_삭제는_저장이_끝난_뒤_처리되어_수정_내용을_덮어쓰지_않는다() throws Exception {
        var saving = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(moderation.checkForEdit(anyLong(), any(), any(), anyList()))
                .thenReturn(new RegistrationCheck(false, ReviewReason.AI_FAILED));
        // 검토 대상 기록은 사연 행을 잠근 저장 트랜잭션 안에서 한다.
        doAnswer(invocation -> {
                    saving.countDown();
                    return release.await(10, TimeUnit.SECONDS);
                })
                .when(moderation)
                .queueForReview(pollId, slug, ReviewReason.AI_FAILED);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<EditPollResponse> edit =
                    executor.submit(() -> service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS)));
            assertThat(saving.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> delete = executor.submit(() -> deleteService.delete(AUTHOR, slug));
            // 삭제가 사연 행 잠금이나 UPDATE에서 기다리기 시작할 시간을 준다.
            Thread.sleep(500);
            release.countDown();
            edit.get(10, TimeUnit.SECONDS);
            delete.get(10, TimeUnit.SECONDS);
        }

        assertThat(pollRow())
                .containsEntry("visibility", "DELETED")
                .containsEntry("title", "저녁 메뉴")
                .containsEntry("revision", 2);
        assertThat(verdictRow()).containsEntry("poll_revision", 2);
    }

    @Test
    void 검사하는_사이_저장된_다른_수정과_문구가_겹치지_않으면_거절하지_않는다() {
        var categoryOnly = new EditPollRequest(null, Category.WORK, null, null, null, null, null, null);
        var target = editor.prepare(AUTHOR, slug, categoryOnly);
        service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        EditPollResponse response = editor.save(AUTHOR, slug, categoryOnly, target, new RegistrationCheck(false, null));

        assertThat(response.category()).isEqualTo(Category.WORK);
        assertThat(pollRow()).containsEntry("title", "저녁 메뉴").containsEntry("revision", 2);
    }

    /** 처음에는 바뀐 문구가 없어 AI가 검사하지 않았는데, 그 사이 다른 수정으로 문구를 바꾸는 요청이 된 경우 */
    @Test
    void AI가_검사하지_않은_문구는_저장하지_않는다() {
        var sameTitle = request("점심 메뉴", null, REASONS);
        var target = editor.prepare(AUTHOR, slug, sameTitle);
        service.edit(AUTHOR, slug, request("저녁 메뉴", null, REASONS));

        assertError(
                () -> editor.save(AUTHOR, slug, sameTitle, target, new RegistrationCheck(false, null)),
                PollErrorCode.POLL_EDIT_CONFLICT);
        assertThat(pollRow()).containsEntry("title", "저녁 메뉴").containsEntry("revision", 2);
    }

    private static EditPollRequest request(String title, JudgeType judgeType, List<ReasonOptionInput> reasonOptions) {
        return new EditPollRequest(title, null, judgeType, null, null, null, null, reasonOptions);
    }

    private void makeReady() {
        jdbc.update("""
                update ai_verdict set status = 'READY', decision_value = 7, body = '요약', model = 'm',
                       prompt_version = 'v1', generated_at = ?
                where poll_id = ?
                """, past(), pollId);
    }

    /** 커밋 뒤 이벤트는 수정 호출이 끝나기 전에 실행기에 들어가므로, 실행 중이거나 대기 중인 작업이 없으면 끝난 것이다. */
    private void awaitAsyncIdle() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (applicationTaskExecutor.getActiveCount() > 0
                || !applicationTaskExecutor.getThreadPoolExecutor().getQueue().isEmpty()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("비동기 작업이 끝나지 않았다");
            }
            Thread.sleep(20);
        }
    }

    private Map<String, Object> pollRow() {
        return jdbc.queryForMap("select title, revision, visibility from poll where id = ?", pollId);
    }

    private Map<String, Object> verdictRow() {
        return jdbc.queryForMap(
                "select status, attempt_count, poll_revision, retry_excluded, decision_value from ai_verdict where poll_id = ?",
                pollId);
    }

    private List<String> reasonBodies() {
        return jdbc.queryForList(
                "select body from reason_option where poll_id = ? order by side, display_order", String.class, pollId);
    }

    private static LocalDateTime past() {
        return LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
