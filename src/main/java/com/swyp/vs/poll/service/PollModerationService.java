package com.swyp.vs.poll.service;

import com.swyp.vs.poll.PollModeration;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.repository.PollRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 잠금이 호출한 쪽의 트랜잭션과 함께 끝나야 하므로 새 트랜잭션을 열지 않는다. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PollModerationService implements PollModeration {

    private final PollRepository pollRepository;

    @Override
    public Optional<Long> lockPublic(String slug) {
        return pollRepository
                .findBySlugForUpdate(slug)
                .filter(poll -> poll.getVisibility() == Visibility.PUBLIC)
                .map(Poll::getId);
    }

    @Override
    public boolean hide(long pollId) {
        return pollRepository.findById(pollId).map(Poll::hide).orElse(false);
    }
}
