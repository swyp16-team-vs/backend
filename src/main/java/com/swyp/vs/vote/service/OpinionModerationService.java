package com.swyp.vs.vote.service;

import com.swyp.vs.vote.OpinionModeration;
import com.swyp.vs.vote.domain.OtherOpinion;
import com.swyp.vs.vote.domain.OtherOpinionVisibility;
import com.swyp.vs.vote.repository.OtherOpinionRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 잠금이 호출한 쪽의 트랜잭션과 함께 끝나야 하므로 새 트랜잭션을 열지 않는다. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class OpinionModerationService implements OpinionModeration {

    private final OtherOpinionRepository opinions;

    @Override
    public Optional<LockedOpinion> lock(String publicId) {
        return opinions.findByPublicIdForUpdate(publicId)
                .map(opinion -> new LockedOpinion(
                        opinion.getVoteId(), opinion.getVisibility() == OtherOpinionVisibility.PUBLIC));
    }

    @Override
    public boolean hide(long opinionId) {
        return opinions.findById(opinionId).map(OtherOpinion::hide).orElse(false);
    }
}
