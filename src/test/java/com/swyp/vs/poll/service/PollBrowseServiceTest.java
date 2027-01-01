package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.ViewerState;
import com.swyp.vs.poll.dto.response.NextPollResponse;
import com.swyp.vs.poll.dto.response.PollCardResponse;
import com.swyp.vs.poll.dto.response.PollCardResult;
import com.swyp.vs.poll.dto.response.PollDetailResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({TestcontainersConfiguration.class, PollBrowseService.class, PollBrowseServiceTest.Config.class})
class PollBrowseServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");
    private static final Viewer GUEST = Viewer.anonymous();

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private PollBrowseService service;

    @Autowired
    private FakeVotes votes;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void 투표_기록을_비운다() {
        // 전체 목록과 전체 건수를 검증하므로 다른 테스트가 남긴 사연을 지운다. 테스트 트랜잭션과 함께 롤백된다.
        DatabaseCleaner.clean(dataSource);
        votes.clear();
    }

    @Test
    void 목록은_최신순이며_커서로_이어서_조회한다() {
        Poll old = persist(Category.DAILY, 3);
        Poll sameTimeFirst = persist(Category.DAILY, 2);
        Poll sameTimeSecond = persist(Category.DAILY, 2);
        Poll latest = persist(Category.DAILY, 1);

        var first = service.getPolls(Set.of(), false, null, 2, GUEST);
        var second = service.getPolls(Set.of(), false, first.meta().nextCursor(), 2, GUEST);

        assertThat(first.items())
                .extracting(PollCardResponse::slug)
                .containsExactly(latest.getSlug(), sameTimeSecond.getSlug());
        assertThat(first.meta().hasNext()).isTrue();
        assertThat(second.items())
                .extracting(PollCardResponse::slug)
                .containsExactly(sameTimeFirst.getSlug(), old.getSlug());
        assertThat(second.meta().hasNext()).isFalse();
        assertThat(second.meta().nextCursor()).isNull();
        assertThat(second.meta().totalCount()).isEqualTo(4);
        assertThat(second.meta().categoryCounts()).isNull();
    }

    @Test
    void 필터는_전체_건수에_적용하고_카테고리별_개수에는_마감_여부만_적용한다() {
        persist(Category.DAILY, 1);
        persist(Category.LOVE, 1);
        persist(Category.LOVE, 30);
        hide(persist(Category.LOVE, 1), "HIDDEN");

        var page = service.getPolls(Set.of(Category.LOVE), true, null, 10, GUEST);

        assertThat(page.items()).hasSize(1);
        assertThat(page.meta().totalCount()).isEqualTo(1);
        assertThat(page.meta().categoryCounts())
                .containsEntry(Category.LOVE, 1L)
                .containsEntry(Category.DAILY, 1L)
                .containsEntry(Category.WORK, 0L)
                .hasSize(9);
    }

    @Test
    void 판결_가능한_사연만_보면_판결한_사연과_내_사연을_목록과_건수에서_뺀다() {
        long deviceId = insertDevice();
        long memberId = insertMember(deviceId);
        Viewer viewer = new Viewer(memberId, deviceId);
        Poll votable = persist(Category.DAILY, 1);
        Poll voted = persist(Category.LOVE, 2);
        Poll mine = persist(Category.WORK, 3, deviceId);
        // 같은 회원이 다른 기기에서 올린 사연
        Poll mineElsewhere = persist(Category.WORK, 4);
        assignAuthor(mineElsewhere, memberId);
        votes.voted.add(voted.getId());

        var openOnly = service.getPolls(Set.of(), true, null, 10, viewer);
        var all = service.getPolls(Set.of(), false, null, 10, viewer);

        assertThat(openOnly.items()).extracting(PollCardResponse::slug).containsExactly(votable.getSlug());
        assertThat(openOnly.meta().totalCount()).isEqualTo(1);
        assertThat(openOnly.meta().categoryCounts())
                .containsEntry(Category.DAILY, 1L)
                .containsEntry(Category.LOVE, 0L)
                .containsEntry(Category.WORK, 0L);
        assertThat(all.items())
                .extracting(PollCardResponse::slug)
                .containsExactly(votable.getSlug(), voted.getSlug(), mine.getSlug(), mineElsewhere.getSlug());
        assertThat(all.meta().totalCount()).isEqualTo(4);
        assertThat(all.meta().categoryCounts()).containsEntry(Category.LOVE, 1L).containsEntry(Category.WORK, 2L);
    }

    @Test
    void 판결_가능한_사연만_볼_때_커서_사연을_판결해도_다음_페이지를_이어서_조회한다() {
        Poll third = persist(Category.DAILY, 3);
        Poll second = persist(Category.DAILY, 2);
        Poll first = persist(Category.DAILY, 1);
        String cursor = service.getPolls(Set.of(), true, null, 1, GUEST).meta().nextCursor();
        votes.voted.add(first.getId());

        var next = service.getPolls(Set.of(), true, cursor, 10, GUEST);

        assertThat(next.items()).extracting(PollCardResponse::slug).containsExactly(second.getSlug(), third.getSlug());
    }

    @Test
    void 없는_커서는_거절한다() {
        assertError(() -> service.getPolls(Set.of(), false, "none", 10, GUEST), PollErrorCode.POLL_INVALID_CURSOR);
    }

    @Test
    void 결과는_마감했거나_투표했을_때만_공개한다() {
        Poll open = persist(Category.DAILY, 1);
        Poll voted = persist(Category.DAILY, 2);
        Poll closed = persist(Category.DAILY, 30);
        votes.tally(open, 4, 17);
        votes.tally(voted, 4, 17);
        votes.tally(closed, 4, 17);
        votes.voted.add(voted.getId());

        var items = service.getPolls(Set.of(), false, null, 10, GUEST).items();

        assertThat(items)
                .extracting(PollCardResponse::viewerState)
                .containsExactly(ViewerState.VOTABLE, ViewerState.VOTED, ViewerState.CLOSED);
        assertThat(items.get(0).result()).isNull();
        assertThat(items.get(0).voteCount()).isEqualTo(4);
        assertThat(items.get(1).result()).isEqualTo(new PollCardResult(4, 6));
        assertThat(items.get(2).result()).isEqualTo(new PollCardResult(4, 6));
    }

    @Test
    void 상세는_이유_선택지와_조회자_상태를_담는다() {
        Poll poll = persist(Category.DAILY, 1);
        entityManager.persist(ReasonOption.create(poll, Side.B, "B 이유", false, 1));
        entityManager.persist(ReasonOption.create(poll, Side.A, "A 이유", false, 1));
        flushAndClear();

        PollDetailResponse detail = service.getPoll(poll.getSlug(), GUEST);

        assertThat(detail.viewerState()).isEqualTo(ViewerState.VOTABLE);
        assertThat(detail.closed()).isFalse();
        assertThat(detail.reasonOptions())
                .extracting(PollDetailResponse.Reason::body)
                .containsExactly("A 이유", "B 이유");
    }

    @Test
    void 글쓴이는_마감_여부보다_우선해서_표시한다() {
        long deviceId = insertDevice();
        Poll poll = persist(Category.DAILY, 30, deviceId);

        assertThat(service.getPoll(poll.getSlug(), new Viewer(null, deviceId)).viewerState())
                .isEqualTo(ViewerState.AUTHOR);
    }

    @ParameterizedTest
    @CsvSource({"DELETED,POLL_DELETED", "HIDDEN,POLL_HIDDEN", "PENDING,POLL_HIDDEN"})
    void 공개_상태가_아니면_상세와_미리보기를_거절한다(String visibility, PollErrorCode expected) {
        Poll poll = persist(Category.DAILY, 1);
        hide(poll, visibility);

        assertError(() -> service.getPoll(poll.getSlug(), GUEST), expected);
        assertError(() -> service.getPreview(poll.getSlug()), expected);
    }

    @Test
    void 없는_사연은_거절한다() {
        assertError(() -> service.getPoll("none", GUEST), PollErrorCode.POLL_NOT_FOUND);
        assertError(() -> service.findNext("none", GUEST), PollErrorCode.POLL_NOT_FOUND);
    }

    @Test
    void 다음_사연은_같은_카테고리_다른_카테고리_패스한_사연_순이다() {
        Poll current = persist(Category.LOVE, 1);
        Poll passed = persist(Category.LOVE, 1);
        Poll other = persist(Category.DAILY, 2);
        Poll same = persist(Category.LOVE, 3);
        votes.passed.add(passed.getId());

        assertThat(next(current)).isEqualTo(same.getSlug());
        votes.voted.add(same.getId());
        assertThat(next(current)).isEqualTo(other.getSlug());
        votes.voted.add(other.getId());
        assertThat(next(current)).isEqualTo(passed.getSlug());
        votes.voted.add(passed.getId());
        assertThat(service.findNext(current.getSlug(), GUEST)).isEmpty();
    }

    @Test
    void 다음_사연에서_마감_비공개_본인_사연은_제외한다() {
        long deviceId = insertDevice();
        Poll current = persist(Category.DAILY, 1);
        persist(Category.DAILY, 30);
        hide(persist(Category.DAILY, 1), "HIDDEN");
        persist(Category.DAILY, 1, deviceId);

        assertThat(service.findNext(current.getSlug(), new Viewer(null, deviceId)))
                .isEmpty();
    }

    private String next(Poll current) {
        return service.findNext(current.getSlug(), GUEST)
                .map(NextPollResponse::slug)
                .orElseThrow();
    }

    private Poll persist(Category category, int hoursAgo) {
        return persist(category, hoursAgo, null);
    }

    /** 기한은 24시간이므로 24시간보다 전에 만든 사연은 마감 상태다. */
    private Poll persist(Category category, int hoursAgo, Long authorDeviceId) {
        Poll poll = entityManager.persist(Poll.create(
                null,
                authorDeviceId,
                "제목",
                category,
                JudgeType.BINARY,
                "A",
                "B",
                "",
                PollDuration.HOURS_24,
                NOW.minus(Duration.ofHours(hoursAgo))));
        flushAndClear();
        return poll;
    }

    private long insertDevice() {
        var manager = entityManager.getEntityManager();
        manager.createNativeQuery("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(REPEAT('ab', 32)))")
                .executeUpdate();
        return ((Number) manager.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
    }

    private long insertMember(long deviceId) {
        var manager = entityManager.getEntityManager();
        manager.createNativeQuery("""
                        INSERT INTO `member` (kakao_subject, nickname, device_id, level_id)
                        VALUES ('browse', '목록 테스트', :deviceId, (SELECT id FROM `level` WHERE level_number = 1))
                        """).setParameter("deviceId", deviceId).executeUpdate();
        return ((Number) manager.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
    }

    private void assignAuthor(Poll poll, long memberId) {
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET author_id = :memberId WHERE id = :id")
                .setParameter("memberId", memberId)
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();
    }

    private void hide(Poll poll, String visibility) {
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = :visibility, "
                        + "deleted_at = IF(:visibility = 'DELETED', UTC_TIMESTAMP(6), NULL) WHERE id = :id")
                .setParameter("visibility", visibility)
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        FakeVotes fakeVotes() {
            return new FakeVotes();
        }
    }

    static class FakeVotes implements PollVoteReader {
        @Override
        public long countVotes(long pollId) {
            return tallies.getOrDefault(pollId, VoteTally.EMPTY).total();
        }

        final Set<Long> voted = new HashSet<>();
        final Set<Long> passed = new HashSet<>();
        private final Map<Long, VoteTally> tallies = new HashMap<>();

        void tally(Poll poll, long total, long scoreSum) {
            tallies.put(poll.getId(), new VoteTally(total, scoreSum));
        }

        void clear() {
            voted.clear();
            passed.clear();
            tallies.clear();
        }

        @Override
        public Map<Long, VoteTally> tally(Collection<Long> pollIds) {
            Map<Long, VoteTally> result = new HashMap<>(tallies);
            result.keySet().retainAll(List.copyOf(pollIds));
            return result;
        }

        @Override
        public Set<Long> findVotedPollIds(Viewer viewer) {
            return voted;
        }

        @Override
        public Set<Long> findPassedPollIds(Viewer viewer) {
            return passed;
        }
    }
}
