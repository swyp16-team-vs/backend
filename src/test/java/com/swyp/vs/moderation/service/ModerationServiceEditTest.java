package com.swyp.vs.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.ReviewReason;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import com.swyp.vs.moderation.repository.ReviewRepository;
import com.swyp.vs.moderation.service.MeaninglessContentChecker.Outcome;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class ModerationServiceEditTest {

    private static final StoryText EDITED = new StoryText("저녁 메뉴", "짜장면", "짬뽕", "");

    @Mock
    private MeaninglessContentChecker meaningless;

    @Mock
    private ReviewRepository reviews;

    @Mock
    private ApplicationEventPublisher events;

    private ModerationService service;

    @BeforeEach
    void setUp() {
        service = new ModerationService(
                new DictionaryProfanityDetector(), meaningless, reviews, events, Clock.systemUTC());
    }

    @Test
    void 사연_문구가_바뀌면_수정_후_사연_전체로_AI_검사를_한다() {
        when(meaningless.check(1L, EDITED)).thenReturn(Outcome.MEANINGFUL);

        RegistrationCheck check = service.checkForEdit(1L, new StoryText("저녁 메뉴", null, null, null), EDITED, List.of());

        assertThat(check).isEqualTo(new RegistrationCheck(false, null));
        verify(meaningless).check(1L, EDITED);
    }

    @Test
    void 이유_선택지만_보냈으면_AI_검사를_하지_않는다() {
        RegistrationCheck check =
                service.checkForEdit(1L, new StoryText(null, null, null, null), EDITED, List.of("든든해요"));

        assertThat(check).isEqualTo(new RegistrationCheck(false, null));
        verify(meaningless, never()).check(anyLong(), any());
    }

    @Test
    void 개인정보_형식은_바뀐_문구와_이유_선택지만_본다() {
        RegistrationCheck check = service.checkForEdit(
                1L,
                new StoryText(null, null, null, null),
                new StoryText("010-1234-5678", "A", "B", ""),
                List.of("연락은 010-9876-5432"));

        assertThat(check.privacyWarning()).isTrue();
    }

    @Test
    void AI_상한을_넘으면_통과시키고_검토_사유를_돌려준다() {
        when(meaningless.check(1L, EDITED)).thenReturn(Outcome.LIMIT_EXCEEDED);

        RegistrationCheck check = service.checkForEdit(1L, new StoryText(null, null, null, ""), EDITED, List.of());

        assertThat(check.reviewReason()).isEqualTo(ReviewReason.AI_LIMIT_EXCEEDED);
    }

    @Test
    void 의미_없는_내용이면_거절한다() {
        when(meaningless.check(1L, EDITED)).thenReturn(Outcome.MEANINGLESS);

        assertThatThrownBy(() -> service.checkForEdit(1L, new StoryText("저녁 메뉴", null, null, null), EDITED, List.of()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode())
                                .isEqualTo(ModerationErrorCode.MODERATION_MEANINGLESS_CONTENT));
    }
}
