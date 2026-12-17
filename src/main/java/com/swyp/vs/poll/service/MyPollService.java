package com.swyp.vs.poll.service;

import static com.swyp.vs.poll.exception.PollErrorCode.*;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.MyPollStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.MyPollCardResponse;
import com.swyp.vs.poll.dto.response.MyPollDetailResponse;
import com.swyp.vs.poll.dto.response.MyPollListMeta;
import com.swyp.vs.poll.dto.response.MyPollPage;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.MyPollCounts;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 글쓴이 본인이 보는 내 사연 목록과 현황. 숨김, 검수 대기 사연도 보여준다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyPollService {

    /** 마감 시각 범위의 열린 끝. DATETIME 범위 안의 먼 과거와 먼 미래다. */
    private static final Instant MIN_EXPIRES = Instant.EPOCH;

    private static final Instant MAX_EXPIRES = Instant.parse("9999-01-01T00:00:00Z");

    private final PollRepository polls;
    private final ReasonOptionRepository reasons;
    private final AiVerdictRepository verdicts;
    private final PollVoteReader pollVoteReader;
    private final Clock clock;

    /** @param status null이면 전체 */
    public MyPollPage getMyPolls(long memberId, MyPollStatus status, int page, int size) {
        Instant now = clock.instant();
        Instant expiresAfter = status == MyPollStatus.OPEN ? now : MIN_EXPIRES;
        Instant expiresUntil = status == MyPollStatus.CLOSED ? now : MAX_EXPIRES;
        Page<Poll> found = polls.findMine(memberId, expiresAfter, expiresUntil, PageRequest.of(page, size));

        Map<Long, VoteTally> tallies =
                pollVoteReader.tally(found.stream().map(Poll::getId).toList());
        List<MyPollCardResponse> items = found.stream()
                .map(poll -> MyPollCardResponse.from(
                        poll, tallies.getOrDefault(poll.getId(), VoteTally.EMPTY), poll.isClosed(now)))
                .toList();

        MyPollCounts counts = polls.countMine(memberId, now);
        MyPollListMeta meta = new MyPollListMeta(
                page, size, found.getTotalElements(), counts.openCount(), counts.closedCount(), found.hasNext());
        return new MyPollPage(items, meta);
    }

    public MyPollDetailResponse getMyPoll(long memberId, String slug) {
        Poll poll = polls.findBySlug(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        if (poll.getVisibility() == Visibility.DELETED || poll.getDeletedAt() != null) {
            throw new BusinessException(POLL_DELETED);
        }
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }

        Instant now = clock.instant();
        boolean closed = poll.isClosed(now);
        boolean isPublic = poll.getVisibility() == Visibility.PUBLIC;
        long voteCount = pollVoteReader
                .tally(List.of(poll.getId()))
                .getOrDefault(poll.getId(), VoteTally.EMPTY)
                .total();
        // 등록 트랜잭션에서 항상 함께 만든다.
        AiVerdict verdict = verdicts.findById(poll.getId())
                .orElseThrow(() -> new IllegalStateException("ai verdict missing: pollId=" + poll.getId()));
        // AI 판결 재시도 API가 거절하는 조건이면 0이다.
        int retriesRemaining = closed || !isPublic || verdict.isRetryExcluded() ? 0 : verdict.remainingRetries();

        return MyPollDetailResponse.from(
                poll,
                closed,
                voteCount,
                verdict.getStatus(),
                retriesRemaining,
                voteCount == 0 && !closed && isPublic,
                reasons.findByPollIdOrderBySideAscDisplayOrderAsc(poll.getId()));
    }
}
