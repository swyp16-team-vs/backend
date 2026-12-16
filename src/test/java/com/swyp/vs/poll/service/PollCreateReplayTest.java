package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollRegistrar.Registered;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PollCreateReplayTest {

    private final PollRegistrar registrar = mock(PollRegistrar.class);
    private final PollCreateService service = new PollCreateService(registrar, mock(ModerationQuery.class));

    @Test
    void 첫_조회_뒤에_같은_요청이_다섯_번째로_저장되면_429_대신_그_사연을_돌려준다() {
        Poll poll = Poll.create(
                1L,
                2L,
                "점심 뭐 먹지",
                Category.DAILY,
                JudgeType.BINARY,
                "a",
                "b",
                "",
                PollDuration.HOURS_24,
                Instant.now());
        when(registrar.findReplay(anyString(), any()))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new Registered(poll, AiVerdictStatus.PENDING, true)));
        doThrow(new BusinessException(PollErrorCode.POLL_DAILY_LIMIT_EXCEEDED))
                .when(registrar)
                .checkDailyLimit(1L);
        var request = new CreatePollRequest(
                "점심 뭐 먹지", Category.DAILY, JudgeType.BINARY, PollDuration.HOURS_24, "a", "b", "", List.of());

        var result = service.create(1L, 2L, UUID.randomUUID().toString(), request);

        assertThat(result.replayed()).isTrue();
        assertThat(result.response().slug()).isEqualTo(poll.getSlug());
    }
}
