package com.swyp.vs.poll.service;

import com.swyp.vs.poll.domain.JudgeType;

/** 판결 생성에 필요한 값. 계정 정보와 이유 선택지는 담지 않는다. */
record VerdictJob(
        long pollId,
        int attempt,
        boolean manual,
        JudgeType judgeType,
        String title,
        String optionA,
        String optionB,
        String body) {

    VerdictJob nextAttempt() {
        return new VerdictJob(pollId, attempt + 1, manual, judgeType, title, optionA, optionB, body);
    }

    /** 본문이 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "VerdictJob[pollId=" + pollId + ", attempt=" + attempt + "]";
    }
}
