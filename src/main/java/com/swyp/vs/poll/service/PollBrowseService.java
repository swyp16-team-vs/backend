package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ViewerState;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.NextPollResponse;
import com.swyp.vs.poll.dto.response.PollCardResponse;
import com.swyp.vs.poll.dto.response.PollDetailResponse;
import com.swyp.vs.poll.dto.response.PollListMeta;
import com.swyp.vs.poll.dto.response.PollPage;
import com.swyp.vs.poll.dto.response.PollPreviewResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.CategoryCount;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollBrowseService {

    /** 첫 페이지의 기준 시각. DATETIME 범위 안의 먼 미래다. */
    private static final Instant FIRST_PAGE = Instant.parse("9999-01-01T00:00:00Z");

    private final PollRepository pollRepository;
    private final ReasonOptionRepository reasonOptionRepository;
    private final PollVoteReader pollVoteReader;
    private final Clock clock;

    /** openOnly면 마감된 사연, 이미 판결한 사연, 내 사연을 목록과 건수에서 모두 뺀다. */
    public PollPage getPolls(Set<Category> categories, boolean openOnly, String cursor, int size, Viewer viewer) {
        Instant now = clock.instant();
        Instant expiresAfter = openOnly ? now : Instant.EPOCH;
        Set<Category> filter = categories.isEmpty() ? EnumSet.allOf(Category.class) : categories;
        Poll base = cursor == null ? null : findCursor(cursor);
        Set<Long> votedIds = pollVoteReader.findVotedPollIds(viewer);
        Set<Long> excludedIds = openOnly ? votedIds : Set.of();
        Viewer excludedAuthor = openOnly ? viewer : Viewer.anonymous();

        List<Poll> found = pollRepository.findPublicPage(
                filter,
                expiresAfter,
                excludedIds,
                excludedAuthor.memberId(),
                excludedAuthor.deviceId(),
                base == null ? FIRST_PAGE : base.getCreatedAt(),
                base == null ? Long.MAX_VALUE : base.getId(),
                Limit.of(size + 1));
        boolean hasNext = found.size() > size;
        List<Poll> polls = hasNext ? found.subList(0, size) : found;

        Map<Long, VoteTally> tallies =
                pollVoteReader.tally(polls.stream().map(Poll::getId).toList());
        List<PollCardResponse> items = polls.stream()
                .map(poll -> PollCardResponse.from(
                        poll,
                        tallies.getOrDefault(poll.getId(), VoteTally.EMPTY),
                        viewerState(poll, viewer, votedIds, now),
                        poll.isClosed(now)))
                .toList();

        PollListMeta meta = new PollListMeta(
                hasNext ? polls.getLast().getSlug() : null,
                hasNext,
                pollRepository.countPublic(
                        filter, expiresAfter, excludedIds, excludedAuthor.memberId(), excludedAuthor.deviceId()),
                cursor == null ? countByCategory(expiresAfter, excludedIds, excludedAuthor) : null);
        return new PollPage(items, meta);
    }

    public PollDetailResponse getPoll(String slug, Viewer viewer) {
        Poll poll = getVisiblePoll(slug);
        Instant now = clock.instant();
        long voteCount = pollVoteReader.countVotes(poll.getId());

        return PollDetailResponse.from(
                poll,
                voteCount,
                viewerState(poll, viewer, pollVoteReader.findVotedPollIds(viewer), now),
                poll.isClosed(now),
                reasonOptionRepository.findByPollIdOrderBySideAscDisplayOrderAsc(poll.getId()));
    }

    /** 기준 사연은 카테고리 확인용이라 공개 상태를 따지지 않는다. */
    public Optional<NextPollResponse> findNext(String slug, Viewer viewer) {
        Poll current = getExistingPoll(slug);
        Set<Long> excludedIds = new HashSet<>(pollVoteReader.findVotedPollIds(viewer));
        excludedIds.add(current.getId());
        return pollRepository
                .findNextCandidates(
                        clock.instant(),
                        excludedIds,
                        pollVoteReader.findPassedPollIds(viewer),
                        current.getCategory(),
                        viewer.memberId(),
                        viewer.deviceId(),
                        Limit.of(1))
                .stream()
                .findFirst()
                .map(NextPollResponse::from);
    }

    public PollPreviewResponse getPreview(String slug) {
        Poll poll = getVisiblePoll(slug);
        return PollPreviewResponse.from(poll, poll.isClosed(clock.instant()));
    }

    private Poll findCursor(String cursor) {
        return pollRepository
                .findBySlug(cursor)
                .orElseThrow(() -> new BusinessException(PollErrorCode.POLL_INVALID_CURSOR));
    }

    private Poll getExistingPoll(String slug) {
        return pollRepository.findBySlug(slug).orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
    }

    private Poll getVisiblePoll(String slug) {
        Poll poll = getExistingPoll(slug);
        if (poll.getVisibility() == Visibility.DELETED) {
            throw new BusinessException(PollErrorCode.POLL_DELETED);
        }
        if (poll.getVisibility() != Visibility.PUBLIC) {
            throw new BusinessException(PollErrorCode.POLL_HIDDEN);
        }
        return poll;
    }

    private Map<Category, Long> countByCategory(Instant expiresAfter, Set<Long> excludedIds, Viewer excludedAuthor) {
        Map<Category, Long> counts = new EnumMap<>(Category.class);
        for (Category category : Category.values()) {
            counts.put(category, 0L);
        }
        for (CategoryCount row : pollRepository.countPublicByCategory(
                expiresAfter, excludedIds, excludedAuthor.memberId(), excludedAuthor.deviceId())) {
            counts.put(row.category(), row.count());
        }
        return counts;
    }

    private static ViewerState viewerState(Poll poll, Viewer viewer, Set<Long> votedIds, Instant now) {
        if (poll.isAuthoredBy(viewer.memberId(), viewer.deviceId())) {
            return ViewerState.AUTHOR;
        }
        if (poll.isClosed(now)) {
            return ViewerState.CLOSED;
        }
        return votedIds.contains(poll.getId()) ? ViewerState.VOTED : ViewerState.VOTABLE;
    }
}
