package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.MyPollStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.MyPollCardResponse;
import com.swyp.vs.poll.dto.response.MyPollDetailResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollBrowseServiceTest.FakeVotes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({TestcontainersConfiguration.class, MyPollService.class, MyPollServiceTest.Config.class})
class MyPollServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private MyPollService service;

    @Autowired
    private FakeVotes votes;

    private long me;
    private long other;

    @BeforeEach
    void setUp() {
        votes.clear();
        me = insertMember("me");
        other = insertMember("other");
    }

    @Test
    void 목록은_삭제된_사연을_빼고_내_사연만_최신순으로_보여준다() {
        Poll old = persist(me, 3);
        Poll hidden = persist(me, 2);
        changeVisibility(hidden, "HIDDEN");
        Poll latest = persist(me, 1);
        changeVisibility(persist(me, 1), "DELETED");
        persist(other, 1);

        var page = service.getMyPolls(me, null, 0, 10);

        assertThat(page.items())
                .extracting(MyPollCardResponse::slug)
                .containsExactly(latest.getSlug(), hidden.getSlug(), old.getSlug());
        assertThat(page.items().get(1).visibility()).isEqualTo(Visibility.HIDDEN);
    }

    @Test
    void 상태로_거르고_진행_중과_마감_건수는_상태와_페이지에_상관없이_전체_기준이다() {
        Poll openOld = persist(me, 2);
        Poll openNew = persist(me, 1);
        Poll closed = persist(me, 30);

        var open = service.getMyPolls(me, MyPollStatus.OPEN, 0, 1);
        var closedPage = service.getMyPolls(me, MyPollStatus.CLOSED, 0, 10);
        var secondOpen = service.getMyPolls(me, MyPollStatus.OPEN, 1, 1);

        assertThat(open.items()).extracting(MyPollCardResponse::slug).containsExactly(openNew.getSlug());
        assertThat(open.meta().totalElements()).isEqualTo(2);
        assertThat(open.meta().hasNext()).isTrue();
        assertThat(open.meta().openCount()).isEqualTo(2);
        assertThat(open.meta().closedCount()).isEqualTo(1);
        assertThat(secondOpen.items()).extracting(MyPollCardResponse::slug).containsExactly(openOld.getSlug());
        assertThat(secondOpen.meta().hasNext()).isFalse();
        assertThat(closedPage.items()).extracting(MyPollCardResponse::slug).containsExactly(closed.getSlug());
        assertThat(closedPage.items().getFirst().closed()).isTrue();
        assertThat(closedPage.meta().openCount()).isEqualTo(2);
    }

    @Test
    void 마감_시각이_지금과_같으면_마감으로_본다() {
        Poll poll = persist(me, 24);

        assertThat(service.getMyPolls(me, MyPollStatus.CLOSED, 0, 10).items())
                .extracting(MyPollCardResponse::slug)
                .containsExactly(poll.getSlug());
        assertThat(service.getMyPolls(me, MyPollStatus.OPEN, 0, 10).items()).isEmpty();
    }

    @Test
    void 내_사연이_없으면_빈_목록과_0건을_돌려준다() {
        var page = service.getMyPolls(me, null, 0, 10);

        assertThat(page.items()).isEmpty();
        assertThat(page.meta().openCount()).isZero();
        assertThat(page.meta().closedCount()).isZero();
    }

    @Test
    void 진행_중인_사연도_결과를_내려준다() {
        Poll poll = persist(me, 1);
        votes.tally(poll, 12, 7, 5);

        var card = service.getMyPolls(me, null, 0, 10).items().getFirst();

        assertThat(card.voteCount()).isEqualTo(12);
        assertThat(card.result()).isEqualTo(new MyPollCardResponse.Result(7, 5));
    }

    @Test
    void 현황은_판결_상태와_남은_재시도와_수정_가능_여부를_돌려준다() {
        Poll poll = persistWithVerdict(me, 1);
        entityManager.persist(ReasonOption.create(poll, Side.A, "든든해요", true, 1));
        flushAndClear();

        MyPollDetailResponse detail = service.getMyPoll(me, poll.getSlug());

        assertThat(detail.aiVerdictStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(detail.aiVerdictRetriesRemaining()).isEqualTo(3);
        assertThat(detail.canEdit()).isTrue();
        assertThat(detail.voteCount()).isZero();
        assertThat(detail.reasonOptions()).containsExactly(new MyPollDetailResponse.Reason(Side.A, "든든해요", true));
    }

    @Test
    void 투표가_있으면_수정할_수_없다() {
        Poll poll = persistWithVerdict(me, 1);
        votes.tally(poll, 1, 1, 0);

        MyPollDetailResponse detail = service.getMyPoll(me, poll.getSlug());

        assertThat(detail.voteCount()).isEqualTo(1);
        assertThat(detail.canEdit()).isFalse();
    }

    @Test
    void 마감됐으면_수정할_수_없고_재시도도_0회다() {
        Poll poll = persistWithVerdict(me, 30);

        MyPollDetailResponse detail = service.getMyPoll(me, poll.getSlug());

        assertThat(detail.closed()).isTrue();
        assertThat(detail.canEdit()).isFalse();
        assertThat(detail.aiVerdictRetriesRemaining()).isZero();
    }

    @Test
    void 공개_상태가_아니면_수정할_수_없고_재시도도_0회다() {
        Poll poll = persistWithVerdict(me, 1);
        changeVisibility(poll, "PENDING");

        MyPollDetailResponse detail = service.getMyPoll(me, poll.getSlug());

        assertThat(detail.visibility()).isEqualTo(Visibility.PENDING);
        assertThat(detail.canEdit()).isFalse();
        assertThat(detail.aiVerdictRetriesRemaining()).isZero();
    }

    @Test
    void 남은_재시도는_수동_상한과_전체_상한_중_작은_쪽이다() {
        Poll poll = persistWithVerdict(me, 1);
        updateVerdict(poll, "status = 'FAILED', attempt_count = 4, manual_retry_count = 1");

        assertThat(service.getMyPoll(me, poll.getSlug()).aiVerdictRetriesRemaining())
                .isEqualTo(1);
    }

    @Test
    void 재시도_제외된_판결은_재시도가_0회다() {
        Poll poll = persistWithVerdict(me, 1);
        updateVerdict(poll, "status = 'FAILED', retry_excluded = true");

        assertThat(service.getMyPoll(me, poll.getSlug()).aiVerdictRetriesRemaining())
                .isZero();
    }

    @Test
    void 남의_사연이면_거절한다() {
        Poll poll = persistWithVerdict(other, 1);

        assertError(() -> service.getMyPoll(me, poll.getSlug()), PollErrorCode.POLL_NOT_AUTHOR);
    }

    @Test
    void 삭제된_사연이면_삭제됨으로_거절한다() {
        Poll poll = persistWithVerdict(me, 1);
        changeVisibility(poll, "DELETED");

        assertError(() -> service.getMyPoll(me, poll.getSlug()), PollErrorCode.POLL_DELETED);
    }

    @Test
    void 없는_사연이면_거절한다() {
        assertError(() -> service.getMyPoll(me, "missing"), PollErrorCode.POLL_NOT_FOUND);
    }

    /** 기한은 24시간이므로 24시간 이상 전에 만든 사연은 마감 상태다. */
    private Poll persist(long authorId, int hoursAgo) {
        Poll poll = entityManager.persist(newPoll(authorId, hoursAgo));
        flushAndClear();
        return poll;
    }

    private Poll persistWithVerdict(long authorId, int hoursAgo) {
        Poll poll = entityManager.persist(newPoll(authorId, hoursAgo));
        entityManager.persist(AiVerdict.pending(poll, poll.getCreatedAt()));
        flushAndClear();
        return poll;
    }

    private static Poll newPoll(long authorId, int hoursAgo) {
        return Poll.create(
                authorId,
                null,
                "제목",
                Category.DAILY,
                JudgeType.BINARY,
                "A",
                "B",
                "",
                PollDuration.HOURS_24,
                NOW.minus(Duration.ofHours(hoursAgo)));
    }

    /** 기본 레벨과 이미지는 V10 시드를 쓴다. */
    private long insertMember(String name) {
        var manager = entityManager.getEntityManager();
        manager.createNativeQuery("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(:name, 256)))")
                .setParameter("name", name)
                .executeUpdate();
        manager.createNativeQuery("""
                        INSERT INTO member (kakao_subject, nickname, device_id, level_id, image_id)
                        SELECT :name, :name, LAST_INSERT_ID(),
                               (SELECT id FROM level WHERE level_number = 1),
                               (SELECT id FROM image_asset WHERE object_key = 'profiles/default.png')
                        """).setParameter("name", name).executeUpdate();
        return ((Number) manager.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
    }

    private void changeVisibility(Poll poll, String visibility) {
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = :visibility, "
                        + "deleted_at = IF(:visibility = 'DELETED', UTC_TIMESTAMP(6), NULL) WHERE id = :id")
                .setParameter("visibility", visibility)
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();
    }

    private void updateVerdict(Poll poll, String assignments) {
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE ai_verdict SET " + assignments + " WHERE poll_id = :id")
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
}
