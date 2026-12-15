package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.swyp.vs.poll.repository.PollRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PollServiceTest {

    private static final long MEMBER_ID = 1L;

    @Mock
    private PollRepository polls;

    @InjectMocks
    private PollQueryService pollService;

    @Test
    void 회원의_공개_사연_개수를_조회한다() {
        given(polls.countPublicPollsByAuthorId(MEMBER_ID)).willReturn(3);

        int count = pollService.countPublicPollsByAuthorId(MEMBER_ID);

        assertThat(count).isEqualTo(3);
    }

    @Test
    void 공개_사연이_없으면_0을_반환한다() {
        given(polls.countPublicPollsByAuthorId(MEMBER_ID)).willReturn(0);

        int count = pollService.countPublicPollsByAuthorId(MEMBER_ID);

        assertThat(count).isZero();
    }


}
