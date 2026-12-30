package com.swyp.vs.reward.domain;

import java.util.Optional;

/** 뱃지 판정 조건. badge.code와 1:1이고 id는 시드(V17, V23)의 고정 id다. 이름과 힌트는 데이터로 관리한다. */
public enum BadgeCode {
    FIRST_VOTE(1),
    FIRST_POLL(2),
    FIRST_SHARE(3),
    VOTE_STREAK_5(4),
    VOTES_100(5),
    VOTES_500(6),
    REASON_10(7),
    FULL_READ_8(8),
    OPINION_10(9),
    MINORITY_5(10),
    MAJORITY_10(11),
    BALANCE_3(12),
    AI_AGREE_10(13),
    AI_DISAGREE_10(14),
    CATEGORY_FRIEND_30(15),
    CATEGORY_LOVE_30(16),
    CATEGORY_FAMILY_30(17),
    CATEGORY_SCHOOL_30(18),
    CATEGORY_WORK_30(19),
    CATEGORY_DAILY_30(20),
    ALL_CATEGORIES(21),
    ATTENDANCE_STREAK_7(22),
    DAWN_VOTES_10(23),
    POPULAR_POLL_30(24),
    SHARE_INFLOW_10(25),
    POLLS_5(26),
    CATEGORY_HOBBY_30(27),
    CATEGORY_HUMOR_30(28);

    private final long id;

    BadgeCode(long id) {
        this.id = id;
    }

    public long id() {
        return id;
    }

    /** 사연 카테고리(FRIEND 등)의 카테고리 뱃지. 기타(ETC)는 뱃지가 없다. */
    public static Optional<BadgeCode> ofCategory(String category) {
        return "ETC".equals(category) ? Optional.empty() : Optional.of(valueOf("CATEGORY_" + category + "_30"));
    }
}
