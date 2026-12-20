package com.swyp.vs.reward.service;

import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.domain.Badge;
import com.swyp.vs.reward.domain.BadgeCode;
import com.swyp.vs.reward.repository.BadgeRepository;
import com.swyp.vs.reward.repository.MemberBadgeRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 뱃지 지급의 단일 통로. 호출하는 쪽의 트랜잭션에 참여한다. */
@Component
@RequiredArgsConstructor
class BadgeGranter {

    private final BadgeRepository badges;
    private final MemberBadgeRepository memberBadges;

    /**
     * 충족한 조건 중 아직 없는 뱃지만 저장하고, 이번에 새로 저장된 뱃지를 반환한다.
     * 가진 뱃지를 먼저 읽어 쓰기를 줄이고, 동시 요청은 INSERT IGNORE의 영향 행으로 한 요청만 해금으로 센다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    List<UnlockedBadge> grant(long memberId, Set<BadgeCode> satisfied, Instant now) {
        if (satisfied.isEmpty()) {
            return List.of();
        }
        Set<Long> owned = memberBadges.findByIdMemberId(memberId).stream()
                .map(owner -> owner.getId().getBadgeId())
                .collect(Collectors.toSet());
        List<UnlockedBadge> unlocked = new ArrayList<>();
        for (Badge badge : badgesOf(satisfied)) {
            if (!owned.contains(badge.getId()) && memberBadges.insertIgnore(memberId, badge.getId(), now) == 1) {
                unlocked.add(new UnlockedBadge(badge.getId(), badge.getName()));
            }
        }
        return unlocked;
    }

    private List<Badge> badgesOf(Set<BadgeCode> codes) {
        Map<BadgeCode, Badge> byCode = new EnumMap<>(BadgeCode.class);
        badges.findAllByOrderByIdAsc().forEach(badge -> byCode.put(badge.getCode(), badge));
        return codes.stream().sorted().map(byCode::get).toList();
    }
}
