package com.swyp.vs.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.swyp.vs.DatabaseCleaner;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.moderation.ModerationQuery.ReviewReason;
import com.swyp.vs.moderation.ModerationQuery.ReviewTarget;
import com.swyp.vs.moderation.domain.ReviewQueued;
import com.swyp.vs.moderation.repository.ReviewRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class ModerationReviewTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private ReviewRepository reviews;

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    private ModerationService service;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        // 고정 대상 id 1의 검토 건수를 검증하므로 다른 테스트가 남긴 검토를 지운다. 테스트 트랜잭션과 함께 롤백된다.
        DatabaseCleaner.clean(dataSource);
        service = new ModerationService(null, null, reviews, events, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void 결정_전_검토가_없으면_새로_만든다() {
        assertThat(service.openReviewIfAbsent(ReviewTarget.POLL, 1L)).isTrue();
        entityManager.flush();

        assertThat(countReviews(1L)).isEqualTo(1);
    }

    @Test
    void 결정_전_검토가_있으면_만들지_않는다() {
        insertReview(1L, NOW.minusSeconds(60), null);

        assertThat(service.openReviewIfAbsent(ReviewTarget.POLL, 1L)).isFalse();
        entityManager.flush();

        assertThat(countReviews(1L)).isEqualTo(1);
    }

    @Test
    void 결정된_검토만_있으면_새로_만든다() {
        insertReview(1L, NOW.minusSeconds(120), NOW.minusSeconds(60));

        assertThat(service.openReviewIfAbsent(ReviewTarget.POLL, 1L)).isTrue();
        entityManager.flush();

        assertThat(countReviews(1L)).isEqualTo(2);
    }

    @Test
    void 다른_유형의_같은_id_검토는_보지_않는다() {
        insertReview(1L, NOW.minusSeconds(60), null);

        assertThat(service.openReviewIfAbsent(ReviewTarget.OPINION, 1L)).isTrue();
    }

    @Test
    void 마지막_결정_시각을_돌려준다() {
        Instant first = NOW.minusSeconds(3600);
        Instant last = NOW.minusSeconds(60);
        insertReview(1L, first.minusSeconds(60), first);
        insertReview(1L, last.minusSeconds(60), last);
        insertReview(1L, NOW, null);
        insertReview(2L, NOW.minusSeconds(60), NOW);

        assertThat(service.findLastDecidedAt(ReviewTarget.POLL, 1L)).contains(last);
    }

    @Test
    void AI_검사_실패도_결정_전_검토가_있으면_새로_만들지_않고_알림은_보낸다() {
        insertReview(1L, NOW.minusSeconds(60), null);

        service.queueForReview(1L, "abc", ReviewReason.AI_LIMIT_EXCEEDED);
        entityManager.flush();

        assertThat(countReviews(1L)).isEqualTo(1);
        verify(events).publishEvent(new ReviewQueued("abc", ReviewReason.AI_LIMIT_EXCEEDED.description()));
    }

    @Test
    void AI_검사_실패는_결정_전_검토가_없으면_새로_만든다() {
        service.queueForReview(1L, "abc", ReviewReason.AI_FAILED);
        entityManager.flush();

        assertThat(countReviews(1L)).isEqualTo(1);
    }

    @Test
    void 결정한_적이_없으면_빈_값이다() {
        insertReview(1L, NOW, null);

        assertThat(service.findLastDecidedAt(ReviewTarget.POLL, 1L)).isEmpty();
    }

    private void insertReview(long targetId, Instant createdAt, Instant decidedAt) {
        entityManager
                .getEntityManager()
                .createNativeQuery("""
                        INSERT INTO review (target_type, target_id, decision, created_at, decided_at)
                        VALUES ('POLL', :targetId, :decision, :createdAt, :decidedAt)
                        """)
                .setParameter("targetId", targetId)
                .setParameter("decision", decidedAt == null ? null : "RESTORE")
                .setParameter("createdAt", createdAt)
                .setParameter("decidedAt", decidedAt)
                .executeUpdate();
    }

    private long countReviews(long targetId) {
        return ((Number) entityManager
                        .getEntityManager()
                        .createNativeQuery(
                                "SELECT COUNT(*) FROM review WHERE target_type = 'POLL' AND target_id = :targetId")
                        .setParameter("targetId", targetId)
                        .getSingleResult())
                .longValue();
    }
}
