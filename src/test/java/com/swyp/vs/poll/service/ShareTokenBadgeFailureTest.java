package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ShareLink;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ShareLinkRepository;
import com.swyp.vs.reward.BadgeAwarder;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class ShareTokenBadgeFailureTest {

    private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");

    @Mock
    PollRepository polls;

    @Mock
    ShareLinkRepository shareLinks;

    @Mock
    TransactionTemplate transaction;

    @Mock
    BadgeAwarder badges;

    @Test
    void 첫_공유_뱃지_처리가_실패해도_토큰은_발급하고_해금은_비어_있다() {
        Poll poll = mock(Poll.class);
        when(poll.getId()).thenReturn(10L);
        when(poll.getVisibility()).thenReturn(Visibility.PUBLIC);
        when(polls.findBySlug("abc")).thenReturn(Optional.of(poll));
        when(shareLinks.findByPollIdAndSharerMemberId(any(), any())).thenReturn(Optional.empty());
        when(shareLinks.findByPollIdAndSharerDeviceId(any(), any())).thenReturn(Optional.empty());
        when(shareLinks.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0, ShareLink.class));
        when(transaction.execute(any()))
                .thenAnswer(invocation ->
                        invocation.getArgument(0, TransactionCallback.class).doInTransaction(null));
        when(badges.awardFirstShare(2L)).thenThrow(new IllegalStateException("db down"));
        var service = new ShareTokenService(polls, shareLinks, transaction, Clock.fixed(NOW, ZoneOffset.UTC), badges);

        var response = service.issue("abc", 2L, 7L);

        assertThat(response.token()).isNotBlank();
        assertThat(response.unlockedBadges()).isEmpty();
    }
}
