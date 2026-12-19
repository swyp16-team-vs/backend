package com.swyp.vs.poll;

public record JudgmentRatio(int a, int b) { // 10점 비율 계산
    public static JudgmentRatio from(long scoreSum, long totalVotes) {
        if (totalVotes <= 0) {
            throw new IllegalArgumentException("판결 비율 계산에는 한 표 이상이 필요합니다.");
        }

        int a = (int) Math.round((double) scoreSum / totalVotes);
        return new JudgmentRatio(a, 10 - a);
    }
}
