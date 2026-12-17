package com.swyp.vs.poll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.poll.PollModeration.LockedPoll;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollDuration;
import com.swyp.vs.poll.domain.Visibility;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
@Import({TestcontainersConfiguration.class, PollModerationService.class})
class PollModerationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private PollModerationService service;

    @Test
    void 공개_사연은_잠그고_id와_공개_여부를_돌려준다() {
        Poll poll = persist();

        assertThat(service.lock(poll.getSlug())).contains(new LockedPoll(poll.getId(), true));
    }

    @Test
    void 없는_사연은_빈_값이다() {
        assertThat(service.lock("missing")).isEmpty();
    }

    @Test
    void 숨김_삭제_사연은_공개가_아니라고_돌려준다() {
        Poll hidden = persist();
        Poll deleted = persist();
        setVisibility(hidden, "HIDDEN");
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = 'DELETED', deleted_at = :at WHERE id = :id")
                .setParameter("at", NOW)
                .setParameter("id", deleted.getId())
                .executeUpdate();
        entityManager.clear();

        assertThat(service.lock(hidden.getSlug())).contains(new LockedPoll(hidden.getId(), false));
        assertThat(service.lock(deleted.getSlug())).contains(new LockedPoll(deleted.getId(), false));
    }

    @Test
    void 공개_사연을_숨긴다() {
        Poll poll = persist();

        assertThat(service.hide(poll.getId())).isTrue();
        entityManager.flush();
        entityManager.clear();

        assertThat(entityManager.find(Poll.class, poll.getId()).getVisibility()).isEqualTo(Visibility.HIDDEN);
    }

    @Test
    void 이미_숨긴_사연은_false를_돌려준다() {
        Poll poll = persist();
        setVisibility(poll, "HIDDEN");

        assertThat(service.hide(poll.getId())).isFalse();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 트랜잭션_밖에서_부르면_거절한다() {
        assertThatThrownBy(() -> service.lock("missing")).isInstanceOf(IllegalTransactionStateException.class);
    }

    private Poll persist() {
        Poll poll = entityManager.persist(Poll.create(
                null, null, "제목", Category.DAILY, JudgeType.BINARY, "A", "B", "", PollDuration.HOURS_24, NOW));
        entityManager.flush();
        entityManager.clear();
        return poll;
    }

    private void setVisibility(Poll poll, String visibility) {
        entityManager
                .getEntityManager()
                .createNativeQuery("UPDATE poll SET visibility = :visibility WHERE id = :id")
                .setParameter("visibility", visibility)
                .setParameter("id", poll.getId())
                .executeUpdate();
        entityManager.clear();
    }
}
