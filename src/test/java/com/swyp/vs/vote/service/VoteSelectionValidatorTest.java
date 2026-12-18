package com.swyp.vs.vote.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollQuery.ReasonOptionSummary;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.vote.domain.InputMode;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.exception.VoteErrorCode;
import java.util.List;
import org.junit.jupiter.api.Test;

class VoteSelectionValidatorTest {

    private static final String OPINION = "A 쪽이 조금 더 현실적이라고 생각해요.";
    private static final ReasonOptionSummary REASON = new ReasonOptionSummary(1L, "a".repeat(22), "A", "든든해요");
    private static final ReasonOptionSummary OTHER =
            new ReasonOptionSummary(2L, "b".repeat(22), "A", ReasonOption.OTHER_BODY);
    private static final List<ReasonOptionSummary> POLL_REASONS = List.of(REASON, OTHER);

    private final VoteSelectionValidator validator = new VoteSelectionValidator();

    @Test
    void 기타를_고르고_기타_의견을_쓰면_통과한다() {
        var selection = validator.validate("BINARY", request(List.of(OTHER.publicId()), OPINION), POLL_REASONS);

        assertThat(selection.selectedReasons()).containsExactly(OTHER);
    }

    @Test
    void 기타와_다른_이유를_함께_골라도_기타_의견이_있으면_통과한다() {
        var selection = validator.validate(
                "BINARY", request(List.of(REASON.publicId(), OTHER.publicId()), OPINION), POLL_REASONS);

        assertThat(selection.selectedReasons()).containsExactly(REASON, OTHER);
    }

    @Test
    void 기타를_고르지_않고_기타_의견도_없으면_통과한다() {
        var selection = validator.validate("BINARY", request(List.of(REASON.publicId()), null), POLL_REASONS);

        assertThat(selection.selectedReasons()).containsExactly(REASON);
    }

    @Test
    void 기타를_골랐는데_기타_의견이_없으면_400이다() {
        assertInvalid(request(List.of(OTHER.publicId()), null));
    }

    @Test
    void 기타를_고르지_않았는데_기타_의견을_보내면_400이다() {
        assertInvalid(request(List.of(REASON.publicId()), OPINION));
        assertInvalid(request(List.of(), OPINION));
    }

    private void assertInvalid(SubmitVoteRequest request) {
        assertThatThrownBy(() -> validator.validate("BINARY", request, POLL_REASONS))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(VoteErrorCode.VOTE_INVALID_REQUEST));
    }

    private static SubmitVoteRequest request(List<String> reasonPublicIds, String otherOpinion) {
        return new SubmitVoteRequest(InputMode.BUTTON, "A", null, reasonPublicIds, otherOpinion, false, null);
    }
}
