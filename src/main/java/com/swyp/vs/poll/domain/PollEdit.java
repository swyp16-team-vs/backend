package com.swyp.vs.poll.domain;

/** 사연 수정 요청. null인 항목은 보내지 않은 것으로 보고 그대로 둔다. */
public record PollEdit(
        String title,
        Category category,
        JudgeType judgeType,
        String optionA,
        String optionB,
        String body,
        PollDuration duration) {}
