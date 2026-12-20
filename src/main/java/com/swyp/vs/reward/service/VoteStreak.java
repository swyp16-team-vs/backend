package com.swyp.vs.reward.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** 연속 판결 판정. 포인트(+5)와 몰입 배심원 뱃지가 같은 기준을 쓰도록 한곳에 둔다. */
final class VoteStreak {

    private VoteStreak() {}

    /**
     * 최근 {@code count}건의 간격이 모두 {@code gap} 이내이고, 그 앞 판결이 없거나 {@code gap}보다 멀면 이번이 연속 기록의 정확히 count번째다.
     * 정확히 그 순간에만 참이라 같은 방문에서는 한 번만 주고, 기록이 끊긴 뒤 다시 채우면 또 준다.
     */
    static boolean reaches(List<Instant> newestFirst, int count, Duration gap) {
        if (newestFirst.size() < count) {
            return false;
        }
        for (int i = 1; i < count; i++) {
            if (exceeds(newestFirst.get(i), newestFirst.get(i - 1), gap)) {
                return false;
            }
        }
        return newestFirst.size() == count || exceeds(newestFirst.get(count), newestFirst.get(count - 1), gap);
    }

    private static boolean exceeds(Instant earlier, Instant later, Duration gap) {
        return Duration.between(earlier, later).compareTo(gap) > 0;
    }
}
