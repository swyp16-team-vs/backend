package com.swyp.vs.vote.dto.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.vs.poll.PollQuery.VotePoll;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.domain.Category;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class VotePollResponseTest {

    private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

    /** 표시 이름이 빠진 카테고리는 투표와 결과 조회가 실패한다. */
    @ParameterizedTest
    @EnumSource(Category.class)
    void 모든_카테고리에_표시_이름이_있다(Category category) {
        var summary = new PollSummary(1L, 1L, 1L, "BINARY", "PUBLIC", NOW.plusSeconds(60));
        var poll = new VotePoll(summary, "slug", "제목", category.name(), "가", "나");

        assertThat(VotePollResponse.from(poll, NOW).category()).isNotBlank().isNotEqualTo(category.name());
    }
}
