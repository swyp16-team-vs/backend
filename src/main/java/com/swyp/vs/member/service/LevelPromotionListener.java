package com.swyp.vs.member.service;

import com.swyp.vs.member.domain.Level;
import com.swyp.vs.member.repository.LevelRepository;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.reward.PointsAccruedEvent;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 포인트 적립과 같은 트랜잭션에서 누적 포인트에 맞게 레벨을 올린다. 회수로는 내리지 않는다. */
@Component
@RequiredArgsConstructor
public class LevelPromotionListener {

    private final LevelRepository levels;
    private final MemberRepository members;
    private final Clock clock;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(PointsAccruedEvent event) {
        Level target = levels.findAllByOrderByLevelNumberAsc().stream()
                .filter(level -> level.getMinPoints() <= event.totalPoints())
                .reduce((lower, higher) -> higher)
                .orElse(null);
        if (target == null) {
            return;
        }
        /*
         * 레벨이 그대로면 회원 행을 갱신하지 않는다.
         * 같은 날 동시 출석에서 대기 중인 요청이 FK 검사로 회원 행에 공유 잠금을 쥐고 있어,
         * 매번 UPDATE하면 데드락이 난다. 오를 때만 UPDATE해 충돌 구간을 레벨업 순간으로 줄인다.
         */
        int current = members.findLevelNumber(event.memberId()).orElse(Integer.MAX_VALUE);
        if (target.getLevelNumber() > current) {
            members.promoteLevel(event.memberId(), target.getId(), clock.instant());
        }
    }
}
