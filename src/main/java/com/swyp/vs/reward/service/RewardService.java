package com.swyp.vs.reward.service;

import com.swyp.vs.reward.RewardQuery;
import com.swyp.vs.reward.repository.PointRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RewardService implements RewardQuery {

    private final PointRepository points;

    @Override
    public int getTotalPoints(long memberId) {
        Integer totalPoints = points.sumDeltaByMemberId(memberId);
        return totalPoints == null ? 0 : totalPoints;
    }
}
