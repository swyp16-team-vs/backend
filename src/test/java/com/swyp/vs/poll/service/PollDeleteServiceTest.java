package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.ErrorCode;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.reward.PointRewarder;
import java.time.Clock;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DataJpaTest
@Import({TestcontainersConfiguration.class, PollDeleteService.class, PollDeleteServiceTest.Config.class})
class PollDeleteServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private PollDeleteService service;

    // 포인트 회수는 PollPointTest에서 실제 빈으로 검증한다.
    @MockitoBean
    private ServerEventLog serverEvents;

    @MockitoBean
    private PointRewarder rewards;

    private long me;
    private long other;

    @BeforeEach
    void setUp() {
        me = insertMember("me");
        other = insertMember("other");
    }

    @Test
    void 삭제하면_소프트_삭제하고_이유_선택지는_보존한다() {
        Poll poll = persist(me);
        entityManager.persist(ReasonOption.create(poll, Side.A, "이유", false, 1));
        flushAndClear();

        service.delete(me, poll.getSlug());
        flushAndClear();

        Poll deleted = entityManager.find(Poll.class, poll.getId());
        assertThat(deleted.getVisibility()).isEqualTo(Visibility.DELETED);
        assertThat(deleted.getDeletedAt()).isEqualTo(NOW);
        assertThat(countReasons(poll)).isEqualTo(1);
    }

    @Test
    void 이미_삭제된_사연은_그대로_두고_성공한다() {
        Poll poll = persist(me);
        Instant firstDeletedAt = NOW.minusSeconds(3600);
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = 'DELETED', deleted_at = :at WHERE id = :id")
                .setParameter("at", firstDeletedAt)
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();

        service.delete(me, poll.getSlug());
        flushAndClear();

        assertThat(entityManager.find(Poll.class, poll.getId()).getDeletedAt()).isEqualTo(firstDeletedAt);
    }

    @Test
    void 숨김_사연도_글쓴이는_삭제할_수_있다() {
        Poll poll = persist(me);
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = 'HIDDEN' WHERE id = :id")
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();

        service.delete(me, poll.getSlug());
        flushAndClear();

        assertThat(entityManager.find(Poll.class, poll.getId()).getVisibility()).isEqualTo(Visibility.DELETED);
    }

    @Test
    void 남의_사연은_삭제하지_못한다() {
        Poll poll = persist(other);

        assertError(() -> service.delete(me, poll.getSlug()), PollErrorCode.POLL_NOT_AUTHOR);
        flushAndClear();
        assertThat(entityManager.find(Poll.class, poll.getId()).getVisibility()).isEqualTo(Visibility.PUBLIC);
    }

    @Test
    void 없는_사연이면_거절한다() {
        assertError(() -> service.delete(me, "missing"), PollErrorCode.POLL_NOT_FOUND);
    }

    private Poll persist(long authorId) {
        Poll poll = entityManager.persist(Poll.create(
                authorId,
                null,
                "제목",
                Category.DAILY,
                JudgeType.BINARY,
                "A",
                "B",
                "",
                PollDuration.HOURS_24,
                NOW.minusSeconds(60)));
        flushAndClear();
        return poll;
    }

    private long countReasons(Poll poll) {
        return ((Number) entityManager
                        .getEntityManager()
                        .createNativeQuery("SELECT COUNT(*) FROM reason_option WHERE poll_id = :id")
                        .setParameter("id", poll.getId())
                        .getSingleResult())
                .longValue();
    }

    /** 기본 레벨과 이미지는 V10 시드를 쓴다. */
    private long insertMember(String name) {
        var manager = entityManager.getEntityManager();
        manager.createNativeQuery("INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX(SHA2(:name, 256)))")
                .setParameter("name", name)
                .executeUpdate();
        manager.createNativeQuery("""
                        INSERT INTO member (kakao_subject, nickname, device_id, level_id)
                        SELECT :name, :name, LAST_INSERT_ID(),
                               (SELECT id FROM level WHERE level_number = 1)
                        """).setParameter("name", name).executeUpdate();
        return ((Number) manager.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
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
    }
}
