package com.swyp.vs.reward.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.swyp.vs.reward.domain.Badge;
import com.swyp.vs.reward.domain.MemberBadge;
import java.util.List;

public record MyBadgesResponse(long totalCount, long earnedCount, long unseenCount, List<BadgeItem> badges) {

    public static MyBadgesResponse of(List<BadgeItem> badges) {
        long earned = badges.stream().filter(BadgeItem::isEarned).count();
        long unseen = badges.stream().filter(b -> b.isEarned() && !b.isSeen()).count();
        return new MyBadgesResponse(badges.size(), earned, unseen, badges);
    }

    /** 잠금 뱃지는 이름과 설명 없이 힌트만 준다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BadgeItem(
            long badgeId,
            String category,
            String status,
            boolean isEarned,
            boolean isSeen,
            String name,
            String description,
            String hint) {

        public static BadgeItem earned(Badge badge, MemberBadge owned) {
            return new BadgeItem(
                    badge.getId(),
                    badge.getCategory(),
                    "EARNED",
                    true,
                    owned.isSeen(),
                    badge.getName(),
                    badge.getDescription(),
                    null);
        }

        public static BadgeItem locked(Badge badge) {
            return new BadgeItem(
                    badge.getId(), badge.getCategory(), "LOCKED", false, false, null, null, badge.getHint());
        }
    }
}
