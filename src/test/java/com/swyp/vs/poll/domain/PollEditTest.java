package com.swyp.vs.poll.domain;

import static com.swyp.vs.poll.domain.PollFixtures.NOW;
import static com.swyp.vs.poll.domain.PollFixtures.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.exception.PollErrorCode;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PollEditTest {

    private static final Instant LATER = NOW.plus(Duration.ofHours(1));

    @Test
    void 내용이_바뀌면_보낸_항목만_고치고_revision을_올린다() {
        Poll poll = poll("점심 메뉴", "짜장면", "짬뽕", "고민돼요");

        boolean changed = poll.edit(edit("저녁 메뉴", null, null, null, null), LATER);

        assertThat(changed).isTrue();
        assertThat(poll.getTitle()).isEqualTo("저녁 메뉴");
        assertThat(poll.getOptionA()).isEqualTo("짜장면");
        assertThat(poll.getBody()).isEqualTo("고민돼요");
        assertThat(poll.getRevision()).isEqualTo(2);
    }

    @Test
    void 판결_방식이_바뀌어도_내용_변경이다() {
        Poll poll = poll();

        assertThat(poll.edit(new PollEdit(null, null, JudgeType.SCALE, null, null, null, null), LATER))
                .isTrue();
        assertThat(poll.getJudgeType()).isEqualTo(JudgeType.SCALE);
        assertThat(poll.getRevision()).isEqualTo(2);
    }

    @Test
    void 공백과_줄바꿈만_다르면_바뀌지_않은_것으로_보고_저장값을_유지한다() {
        Poll poll = poll("점심 메뉴", "짜장면", "짬뽕", "고민돼요\n진짜로");

        boolean changed = poll.edit(edit("  점심   메뉴 ", "짜장면", null, null, "고민돼요 \n\n 진짜로"), LATER);

        assertThat(changed).isFalse();
        assertThat(poll.getTitle()).isEqualTo("점심 메뉴");
        assertThat(poll.getBody()).isEqualTo("고민돼요\n진짜로");
        assertThat(poll.getRevision()).isEqualTo(1);
    }

    @Test
    void 다른_항목이_바뀌어도_공백만_다른_항목은_저장값을_유지한다() {
        Poll poll = poll("점심 메뉴", "짜장면", "짬뽕", "");

        poll.edit(edit(" 점심 메뉴", "볶음밥", null, null, null), LATER);

        assertThat(poll.getTitle()).isEqualTo("점심 메뉴");
        assertThat(poll.getOptionA()).isEqualTo("볶음밥");
    }

    @Test
    void 설명을_빈_문자열로_지울_수_있다() {
        Poll poll = poll("점심 메뉴", "짜장면", "짬뽕", "고민돼요");

        assertThat(poll.edit(edit(null, null, null, null, ""), LATER)).isTrue();
        assertThat(poll.getBody()).isEmpty();
    }

    @Test
    void 카테고리와_기한만_바뀌면_내용_변경이_아니다() {
        Poll poll = poll();

        boolean changed =
                poll.edit(new PollEdit(null, Category.LOVE, null, null, null, null, PollDuration.HOURS_12), LATER);

        assertThat(changed).isFalse();
        assertThat(poll.getCategory()).isEqualTo(Category.LOVE);
        assertThat(poll.getRevision()).isEqualTo(1);
    }

    @Test
    void 기한은_수정_시각이_아니라_최초_등록_시각_기준으로_다시_계산한다() {
        Poll poll = poll();

        poll.edit(new PollEdit(null, null, null, null, null, null, PollDuration.DAYS_3), NOW.plus(Duration.ofHours(5)));

        assertThat(poll.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(3)));
    }

    @Test
    void 기한을_보내지_않으면_마감_시각을_유지한다() {
        Poll poll = poll();
        Instant before = poll.getExpiresAt();

        poll.edit(edit("새 제목", null, null, null, null), LATER);

        assertThat(poll.getExpiresAt()).isEqualTo(before);
    }

    @Test
    void 이미_지난_기한이면_거절하고_아무것도_바꾸지_않는다() {
        Poll poll = poll();
        Instant before = poll.getExpiresAt();

        assertError(
                () -> poll.edit(
                        new PollEdit("새 제목", Category.LOVE, null, null, null, null, PollDuration.HOURS_3),
                        NOW.plus(Duration.ofHours(4))),
                PollErrorCode.POLL_DURATION_ALREADY_PASSED);

        assertThat(poll.getTitle()).isEqualTo("오늘 점심 뭐 먹을까?");
        assertThat(poll.getCategory()).isEqualTo(Category.DAILY);
        assertThat(poll.getExpiresAt()).isEqualTo(before);
    }

    @Test
    void 새_기한이_지금과_같으면_이미_지난_것으로_본다() {
        Poll poll = poll();

        assertError(
                () -> poll.edit(
                        new PollEdit(null, null, null, null, null, null, PollDuration.HOURS_3),
                        NOW.plus(Duration.ofHours(3))),
                PollErrorCode.POLL_DURATION_ALREADY_PASSED);
    }

    @Test
    void 길이가_맞지_않으면_거절하고_아무것도_바꾸지_않는다() {
        Poll poll = poll();

        assertError(
                () -> poll.edit(edit("새 제목", "가".repeat(101), null, null, null), LATER),
                CommonErrorCode.COMMON_VALIDATION_FAILED);

        assertThat(poll.getTitle()).isEqualTo("오늘 점심 뭐 먹을까?");
        assertThat(poll.getRevision()).isEqualTo(1);
    }

    @Test
    void 투표가_있으면_수정할_수_없다() {
        Poll poll = poll();
        hide(poll);

        // 투표가 가장 먼저 걸린다.
        assertError(() -> poll.requireEditable(true, NOW.plus(Duration.ofDays(2))), PollErrorCode.POLL_HAS_VOTES);
    }

    @Test
    void 마감됐으면_수정할_수_없다() {
        Poll poll = poll();

        assertError(() -> poll.requireEditable(false, poll.getExpiresAt()), PollErrorCode.POLL_ALREADY_CLOSED);
    }

    @Test
    void 공개_상태가_아니면_수정할_수_없다() {
        Poll poll = poll();
        hide(poll);

        assertError(() -> poll.requireEditable(false, LATER), PollErrorCode.POLL_NOT_EDITABLE);
    }

    @Test
    void 투표_없이_마감_전_공개_상태면_수정할_수_있다() {
        assertThatCode(() -> poll().requireEditable(false, LATER)).doesNotThrowAnyException();
    }

    private static PollEdit edit(String title, String optionA, String optionB, JudgeType judgeType, String body) {
        return new PollEdit(title, null, judgeType, optionA, optionB, body, null);
    }

    private static void hide(Poll poll) {
        ReflectionTestUtils.setField(poll, "visibility", Visibility.HIDDEN);
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
