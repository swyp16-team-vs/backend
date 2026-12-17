package com.swyp.vs.poll.domain;

import static com.swyp.vs.poll.domain.PollFixtures.NOW;
import static com.swyp.vs.poll.domain.PollFixtures.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.common.exception.BusinessException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PollTest {

    @Test
    void 생성하면_공개_상태이고_기한만큼_뒤에_마감된다() {
        Poll poll = poll("제목", "A", "B", "설명");

        assertThat(poll.getVisibility()).isEqualTo(Visibility.PUBLIC);
        assertThat(poll.getRevision()).isEqualTo(1);
        assertThat(poll.getSlug()).matches("[A-Za-z0-9_-]{22}");
        assertThat(poll.getCreatedAt()).isEqualTo(NOW);
        assertThat(poll.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
    }

    @Test
    void 설명이_없으면_빈_문자열로_저장한다() {
        assertThat(poll("제목", "A", "B", null).getBody()).isEmpty();
    }

    @Test
    void slug는_매번_다르다() {
        assertThat(poll("제목", "A", "B", "").getSlug())
                .isNotEqualTo(poll("제목", "A", "B", "").getSlug());
    }

    @ParameterizedTest
    @CsvSource({"2,1,1,0", "100,100,100,3000"})
    void 글자_수_경계값은_허용한다(int title, int optionA, int optionB, int body) {
        assertThatCode(() -> poll("가".repeat(title), "가".repeat(optionA), "가".repeat(optionB), "가".repeat(body)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"1,1,1,0", "101,1,1,0", "2,0,1,0", "2,101,1,0", "2,1,0,0", "2,1,101,0", "2,1,1,3001"})
    void 글자_수를_벗어나면_거절한다(int title, int optionA, int optionB, int body) {
        assertThatThrownBy(() -> poll("가".repeat(title), "가".repeat(optionA), "가".repeat(optionB), "가".repeat(body)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 글자_수는_이모지를_한_글자로_센다() {
        assertThatCode(() -> poll("😀".repeat(100), "A", "B", "")).doesNotThrowAnyException();
    }

    @Test
    void 판결_방식과_맞지_않는_쪽의_이유는_거절한다() {
        Poll binary = poll("제목", "A", "B", "");

        assertThatThrownBy(() -> ReasonOption.create(binary, Side.COMMON, "이유", false, 1))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 이유_선택지가_100자를_넘으면_거절한다() {
        Poll binary = poll("제목", "A", "B", "");

        assertThatThrownBy(() -> ReasonOption.create(binary, Side.A, "가".repeat(101), false, 1))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 삭제하면_삭제_상태와_시각을_남긴다() {
        Poll poll = poll();
        Instant deletedAt = NOW.plusSeconds(60);

        assertThat(poll.delete(deletedAt)).isTrue();

        assertThat(poll.getVisibility()).isEqualTo(Visibility.DELETED);
        assertThat(poll.getDeletedAt()).isEqualTo(deletedAt);
        assertThat(poll.isDeleted()).isTrue();
    }

    @Test
    void 이미_삭제된_사연은_다시_삭제해도_처음_시각을_유지한다() {
        Poll poll = poll();
        poll.delete(NOW);

        assertThat(poll.delete(NOW.plusSeconds(60))).isFalse();

        assertThat(poll.getDeletedAt()).isEqualTo(NOW);
    }

    @Test
    void 공개_사연을_숨기면_숨김_상태가_된다() {
        Poll poll = PollFixtures.poll();

        assertThat(poll.hide()).isTrue();
        assertThat(poll.getVisibility()).isEqualTo(Visibility.HIDDEN);
    }

    @Test
    void 이미_숨긴_사연은_다시_숨기지_않는다() {
        Poll poll = PollFixtures.poll();
        poll.hide();

        assertThat(poll.hide()).isFalse();
    }

    @Test
    void 삭제된_사연은_숨기지_않고_삭제_상태를_유지한다() {
        Poll poll = PollFixtures.poll();
        poll.delete(NOW);

        assertThat(poll.hide()).isFalse();
        assertThat(poll.getVisibility()).isEqualTo(Visibility.DELETED);
    }
}
