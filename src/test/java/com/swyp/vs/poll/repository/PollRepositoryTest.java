package com.swyp.vs.poll.repository;

import static com.swyp.vs.poll.domain.PollFixtures.NOW;
import static com.swyp.vs.poll.domain.PollFixtures.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.poll.PollSummary;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ReasonOption;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.service.PollQueryService;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

@DataJpaTest
@Import({TestcontainersConfiguration.class, PollQueryService.class})
class PollRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private PollRepository pollRepository;

    @Autowired
    private ReasonOptionRepository reasonOptionRepository;

    @Autowired
    private AiVerdictRepository aiVerdictRepository;

    @Autowired
    private PollQueryService pollQueryService;

    @Test
    void slug로_사연을_조회한다() {
        Poll saved = persistPoll();

        Poll found = pollRepository.findBySlug(saved.getSlug()).orElseThrow();

        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getCreatedAt()).isEqualTo(NOW);
        assertThat(found.getExpiresAt()).isEqualTo(saved.getExpiresAt());
    }

    @Test
    void 이유_선택지는_쪽과_순서대로_조회한다() {
        Poll saved = pollRepository.save(poll());
        reasonOptionRepository.save(ReasonOption.create(saved, Side.B, "B1", false, 1));
        reasonOptionRepository.save(ReasonOption.create(saved, Side.A, "A2", false, 2));
        reasonOptionRepository.save(ReasonOption.create(saved, Side.A, "A1", true, 1));
        flushAndClear();

        assertThat(reasonOptionRepository.findByPollIdOrderBySideAscDisplayOrderAsc(saved.getId()))
                .extracting(ReasonOption::getBody)
                .containsExactly("A1", "A2", "B1");
    }

    @Test
    void AI_판결은_대기_상태로_저장한다() {
        Poll saved = pollRepository.save(poll());
        aiVerdictRepository.save(AiVerdict.pending(saved, NOW));
        flushAndClear();

        AiVerdict found = aiVerdictRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(AiVerdictStatus.PENDING);
        assertThat(found.getAttemptCount()).isEqualTo(1);
        assertThat(found.getPollRevision()).isEqualTo(1);
    }

    @Test
    void 대기_상태의_AI_판결에는_결정값을_저장할_수_없다() {
        Poll saved = pollRepository.save(poll());
        aiVerdictRepository.save(AiVerdict.pending(saved, NOW));
        entityManager.flush();

        assertThatThrownBy(() -> entityManager
                        .getEntityManager()
                        .createNativeQuery("UPDATE ai_verdict SET decision_value = 5 WHERE poll_id = :pollId")
                        .setParameter("pollId", saved.getId())
                        .executeUpdate())
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("ck_ai_verdict_result");
    }

    @Test
    void 다른_도메인에는_권한_판단에_필요한_값만_공개한다() {
        Poll saved = persistPoll();

        assertThat(pollQueryService.findBySlug(saved.getSlug()))
                .contains(new PollSummary(saved.getId(), null, null, "BINARY", "PUBLIC", saved.getExpiresAt()));
        assertThat(pollQueryService.findBySlug("none")).isEmpty();
    }

    private Poll persistPoll() {
        Poll saved = pollRepository.save(poll());
        flushAndClear();
        return saved;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
