package com.swyp.vs.reward.service;

import com.swyp.vs.reward.UnlockedBadge;
import com.swyp.vs.reward.domain.Badge;
import com.swyp.vs.reward.domain.MemberBadge;
import com.swyp.vs.reward.dto.response.ClaimedToastsResponse;
import com.swyp.vs.reward.dto.response.MyBadgesResponse;
import com.swyp.vs.reward.dto.response.MyBadgesResponse.BadgeItem;
import com.swyp.vs.reward.repository.BadgeRepository;
import com.swyp.vs.reward.repository.MemberBadgeRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BadgeService {

    private final BadgeRepository badges;
    private final MemberBadgeRepository memberBadges;

    public MyBadgesResponse getMyBadges(long memberId) {
        Map<Long, MemberBadge> owned = memberBadges.findByIdMemberId(memberId).stream()
                .collect(Collectors.toMap(owner -> owner.getId().getBadgeId(), Function.identity()));
        List<BadgeItem> items = badges.findAllByOrderByIdAsc().stream()
                .map(badge -> owned.containsKey(badge.getId())
                        ? BadgeItem.earned(badge, owned.get(badge.getId()))
                        : BadgeItem.locked(badge))
                .toList();
        return MyBadgesResponse.of(items);
    }

    @Transactional
    public void markAllSeen(long memberId) {
        memberBadges.markAllSeen(memberId);
    }

    /** 미수령 행을 잠근 뒤 수령 처리해, 여러 기기에서 동시에 불러도 같은 뱃지는 한 요청에만 돌려준다. */
    @Transactional
    public ClaimedToastsResponse claimToasts(long memberId) {
        List<Long> badgeIds = memberBadges.lockUntoastedBadgeIds(memberId);
        if (badgeIds.isEmpty()) {
            return new ClaimedToastsResponse(List.of());
        }
        memberBadges.markToasted(memberId, badgeIds);
        Map<Long, Badge> byId =
                badges.findAllByOrderByIdAsc().stream().collect(Collectors.toMap(Badge::getId, Function.identity()));
        return new ClaimedToastsResponse(badgeIds.stream()
                .map(byId::get)
                .map(badge -> new UnlockedBadge(badge.getId(), badge.getName()))
                .toList());
    }
}
